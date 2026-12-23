import { createHash } from "node:crypto";
import { decryptPurchaseToken, encryptPurchaseToken } from "./token-crypto.js";

export function hashPurchaseToken(purchaseToken) {
  return createHash("sha256").update(purchaseToken, "utf8").digest("hex");
}

export class PurchaseOwnershipRepository {
  constructor(pool, { encryptionKey }) {
    this.pool = pool;
    this.encryptionKey = encryptionKey;
  }

  async claimOrUpdate({ purchaseToken, linkedPurchaseToken = null, firebaseUid, verification }) {
    if (typeof purchaseToken !== "string" || purchaseToken.length === 0 ||
        typeof firebaseUid !== "string" || firebaseUid.length === 0) {
      throw new TypeError("A purchase token and authenticated Firebase UID are required.");
    }
    if (linkedPurchaseToken !== null &&
        (typeof linkedPurchaseToken !== "string" || linkedPurchaseToken.length === 0)) {
      throw new TypeError("The linked purchase token must be a non-empty string.");
    }
    const tokenHash = hashPurchaseToken(purchaseToken);
    const linkedHash = linkedPurchaseToken ? hashPurchaseToken(linkedPurchaseToken) : null;
    if (linkedHash === tokenHash) return false;
    const encrypted = encryptPurchaseToken(purchaseToken, this.encryptionKey);
    const client = await this.pool.connect();
    try {
      await client.query("BEGIN");

      // Serialize ownership-graph changes for both ends of this edge. Without
      // these transaction-scoped locks, a child claim and a late predecessor
      // claim could each observe an incomplete graph and split one Play chain
      // across two Firebase accounts.
      const lockHashes = [...new Set([tokenHash, linkedHash].filter(Boolean))].sort();
      for (const lockHash of lockHashes) {
        await client.query(
          "SELECT pg_advisory_xact_lock(hashtextextended($1, 0))",
          [lockHash]
        );
      }

      if (linkedHash) {
        const linkedOwner = await client.query(
          "SELECT firebase_uid FROM play_purchase_ownership WHERE purchase_token_sha256 = $1 FOR UPDATE",
          [linkedHash]
        );
        if (linkedOwner.rowCount === 1 && linkedOwner.rows[0].firebase_uid !== firebaseUid) {
          await client.query("COMMIT");
          return false;
        }
        const cycleCheck = await client.query(
          `WITH RECURSIVE purchase_chain(token_hash, linked_hash) AS (
             SELECT purchase_token_sha256, linked_purchase_token_sha256
             FROM play_purchase_ownership WHERE purchase_token_sha256 = $1
             UNION
             SELECT parent.purchase_token_sha256, parent.linked_purchase_token_sha256
             FROM play_purchase_ownership parent
             JOIN purchase_chain child ON parent.purchase_token_sha256 = child.linked_hash
           )
           SELECT EXISTS (
             SELECT 1 FROM purchase_chain WHERE token_hash = $2
           ) AS would_create_cycle`,
          [linkedHash, tokenHash]
        );
        if (cycleCheck.rows[0]?.would_create_cycle === true) {
          await client.query("COMMIT");
          return false;
        }
      }

      // A replacement may arrive before its predecessor is claimed. If that
      // predecessor is claimed later, walk forward through existing descendants
      // so the chain cannot be split across Firebase accounts.
      const descendantOwners = await client.query(
        `WITH RECURSIVE purchase_descendants(token_hash, firebase_uid, linked_hash) AS (
           SELECT purchase_token_sha256, firebase_uid, linked_purchase_token_sha256
           FROM play_purchase_ownership WHERE linked_purchase_token_sha256 = $1
           UNION
           SELECT child.purchase_token_sha256, child.firebase_uid, child.linked_purchase_token_sha256
           FROM play_purchase_ownership child
           JOIN purchase_descendants parent ON child.linked_purchase_token_sha256 = parent.token_hash
         )
         SELECT EXISTS (
           SELECT 1 FROM purchase_descendants WHERE firebase_uid <> $2
         ) AS has_foreign_owner`,
        [tokenHash, firebaseUid]
      );
      if (descendantOwners.rows[0]?.has_foreign_owner === true) {
        await client.query("COMMIT");
        return false;
      }

      const result = await client.query(
        `INSERT INTO play_purchase_ownership
          (purchase_token_sha256, firebase_uid, product_id, entitlement, expiry_time, auto_renew_enabled,
           token_ciphertext, token_iv, token_auth_tag, token_key_version, linked_purchase_token_sha256, last_verified_at)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, NOW())
         ON CONFLICT (purchase_token_sha256) DO UPDATE SET
           product_id = EXCLUDED.product_id,
           entitlement = EXCLUDED.entitlement,
           expiry_time = EXCLUDED.expiry_time,
           auto_renew_enabled = EXCLUDED.auto_renew_enabled,
           token_ciphertext = EXCLUDED.token_ciphertext,
           token_iv = EXCLUDED.token_iv,
           token_auth_tag = EXCLUDED.token_auth_tag,
           token_key_version = EXCLUDED.token_key_version,
           linked_purchase_token_sha256 = EXCLUDED.linked_purchase_token_sha256,
           last_verified_at = NOW()
         WHERE play_purchase_ownership.firebase_uid = EXCLUDED.firebase_uid
         RETURNING firebase_uid`,
        [
          tokenHash, firebaseUid, verification.productId, verification.entitlement,
          verification.expiryTime, verification.autoRenewEnabled,
          encrypted.ciphertext, encrypted.iv, encrypted.authTag, encrypted.keyVersion, linkedHash
        ]
      );
      await client.query("COMMIT");
      return result.rowCount === 1;
    } catch (error) {
      await client.query("ROLLBACK");
      if (error?.code === "23505") return false;
      throw error;
    } finally {
      client.release();
    }
  }

  async findPurchaseTokenForNotification(purchaseToken) {
    const tokenHash = hashPurchaseToken(purchaseToken);
    const result = await this.pool.query(
      `SELECT token_ciphertext, token_iv, token_auth_tag, token_key_version
       FROM play_purchase_ownership WHERE purchase_token_sha256 = $1`,
      [tokenHash]
    );
    if (result.rowCount !== 1) return null;
    const row = result.rows[0];
    if (!row.token_ciphertext || !row.token_iv || !row.token_auth_tag || !row.token_key_version) return null;
    return decryptPurchaseToken({
      ciphertext: row.token_ciphertext,
      iv: row.token_iv,
      authTag: row.token_auth_tag,
      keyVersion: row.token_key_version
    }, this.encryptionKey);
  }

  async updateFromNotification({ purchaseToken, verification, messageId, leaseGeneration }) {
    const tokenHash = hashPurchaseToken(purchaseToken);
    const client = await this.pool.connect();
    try {
      await client.query("BEGIN");
      const lease = await client.query(
        `SELECT lease_generation FROM play_rtdn_event_ledger
         WHERE message_id = $1 AND processing_status = 'PROCESSING'
         FOR UPDATE`,
        [messageId]
      );
      if (lease.rowCount !== 1 || Number(lease.rows[0].lease_generation) !== Number(leaseGeneration)) {
        await client.query("COMMIT");
        return false;
      }
      const result = await client.query(
        `UPDATE play_purchase_ownership
         SET product_id = $2, entitlement = $3, expiry_time = $4,
             auto_renew_enabled = $5, last_verified_at = NOW()
         WHERE purchase_token_sha256 = $1
         RETURNING firebase_uid`,
        [tokenHash, verification.productId, verification.entitlement, verification.expiryTime, verification.autoRenewEnabled]
      );
      await client.query("COMMIT");
      return result.rowCount === 1;
    } catch (error) {
      await client.query("ROLLBACK");
      throw error;
    } finally {
      client.release();
    }
  }

  async markExpiredFromNotification(purchaseToken, { messageId, leaseGeneration }) {
    const tokenHash = hashPurchaseToken(purchaseToken);
    const client = await this.pool.connect();
    try {
      await client.query("BEGIN");
      const lease = await client.query(
        `SELECT lease_generation FROM play_rtdn_event_ledger
         WHERE message_id = $1 AND processing_status = 'PROCESSING'
         FOR UPDATE`,
        [messageId]
      );
      if (lease.rowCount !== 1 || Number(lease.rows[0].lease_generation) !== Number(leaseGeneration)) {
        await client.query("COMMIT");
        return false;
      }
      const result = await client.query(
        `UPDATE play_purchase_ownership
         SET entitlement = 'EXPIRED', auto_renew_enabled = FALSE, last_verified_at = NOW()
         WHERE purchase_token_sha256 = $1
         RETURNING firebase_uid`,
        [tokenHash]
      );
      await client.query("COMMIT");
      return result.rowCount === 1;
    } catch (error) {
      await client.query("ROLLBACK");
      throw error;
    } finally {
      client.release();
    }
  }

  async beginRtdnEvent({ messageId, purchaseToken }) {
    if (typeof messageId !== "string" || messageId.length < 1 || messageId.length > 256) {
      throw new TypeError("A valid Pub/Sub message ID is required.");
    }
    const tokenHash = hashPurchaseToken(purchaseToken);
    const client = await this.pool.connect();
    try {
      await client.query("BEGIN");
      const inserted = await client.query(
        `INSERT INTO play_rtdn_event_ledger
          (message_id, purchase_token_sha256, processing_status, lease_generation)
         VALUES ($1, $2, 'PROCESSING', 1)
         ON CONFLICT (message_id) DO NOTHING
         RETURNING message_id`,
        [messageId, tokenHash]
      );
      if (inserted.rowCount === 1) {
        await client.query("COMMIT");
        return { status: "CLAIMED", leaseGeneration: 1 };
      }
      const existing = await client.query(
        "SELECT purchase_token_sha256, processing_status, updated_at, lease_generation FROM play_rtdn_event_ledger WHERE message_id = $1 FOR UPDATE",
        [messageId]
      );
      if (existing.rowCount !== 1 || existing.rows[0].purchase_token_sha256 !== tokenHash) {
        await client.query("COMMIT");
        return { status: "CONFLICT" };
      }
      const row = existing.rows[0];
      if (row.processing_status === "PROCESSED") {
        await client.query("COMMIT");
        return { status: "DUPLICATE" };
      }
      if (row.processing_status === "PROCESSING" &&
          Date.now() - new Date(row.updated_at).getTime() < 5 * 60 * 1000) {
        await client.query("COMMIT");
        return { status: "IN_PROGRESS" };
      }
      const reclaimed = await client.query(
        `UPDATE play_rtdn_event_ledger
         SET processing_status = 'PROCESSING', attempts = attempts + 1,
             lease_generation = lease_generation + 1,
             updated_at = NOW(), last_error_code = NULL
         WHERE message_id = $1
         RETURNING lease_generation`,
        [messageId]
      );
      await client.query("COMMIT");
      return { status: "CLAIMED", leaseGeneration: reclaimed.rows[0].lease_generation };
    } catch (error) {
      await client.query("ROLLBACK");
      throw error;
    } finally {
      client.release();
    }
  }

  async completeRtdnEvent(messageId, leaseGeneration) {
    const result = await this.pool.query(
      `UPDATE play_rtdn_event_ledger
       SET processing_status = 'PROCESSED', processed_at = NOW(),
           updated_at = NOW(), last_error_code = NULL
       WHERE message_id = $1 AND processing_status = 'PROCESSING'
         AND lease_generation = $2`,
      [messageId, leaseGeneration]
    );
    return result.rowCount === 1;
  }

  async failRtdnEvent(messageId, leaseGeneration, errorCode = "PROCESSING_FAILED") {
    await this.pool.query(
      `UPDATE play_rtdn_event_ledger
       SET processing_status = 'FAILED', updated_at = NOW(), last_error_code = $2
       WHERE message_id = $1 AND processing_status = 'PROCESSING'
         AND lease_generation = $3`,
      [messageId, String(errorCode).slice(0, 80), leaseGeneration]
    );
  }

  async consumeRateLimit(key, limit, windowSeconds) {
    if (typeof key !== "string" || key.length < 1 ||
        !Number.isInteger(limit) || limit < 1 ||
        !Number.isInteger(windowSeconds) || windowSeconds < 1 || windowSeconds > 3600) {
      throw new TypeError("Rate limit key, limit, or window is invalid.");
    }
    const keyHash = createHash("sha256").update(key, "utf8").digest("hex");
    const result = await this.pool.query(
      `INSERT INTO billing_rate_limit_buckets (key_hash, window_epoch, request_count)
       VALUES ($1, floor(extract(epoch FROM clock_timestamp()) / $2)::bigint, 1)
       ON CONFLICT (key_hash) DO UPDATE SET
         window_epoch = EXCLUDED.window_epoch,
         request_count = CASE
           WHEN billing_rate_limit_buckets.window_epoch = EXCLUDED.window_epoch
             THEN billing_rate_limit_buckets.request_count + 1
           ELSE 1
         END
       RETURNING request_count, window_epoch`,
      [keyHash, windowSeconds]
    );
    const row = result.rows[0];
    const resetAt = (Number(row.window_epoch) + windowSeconds) * 1000;
    return { allowed: Number(row.request_count) <= limit, remaining: Math.max(0, limit - Number(row.request_count)), resetAt };
  }

  async checkConnection() {
    await this.pool.query("SELECT 1");
    return true;
  }

  async close() {
    await this.pool.end();
  }
}

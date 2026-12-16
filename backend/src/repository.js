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
      if (linkedHash) {
        const linkedOwner = await client.query(
          "SELECT firebase_uid FROM play_purchase_ownership WHERE purchase_token_sha256 = $1 FOR UPDATE",
          [linkedHash]
        );
        if (linkedOwner.rowCount === 1 && linkedOwner.rows[0].firebase_uid !== firebaseUid) {
          await client.query("COMMIT");
          return false;
        }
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

  async updateFromNotification({ purchaseToken, verification }) {
    const tokenHash = hashPurchaseToken(purchaseToken);
    const result = await this.pool.query(
      `UPDATE play_purchase_ownership
       SET product_id = $2, entitlement = $3, expiry_time = $4,
           auto_renew_enabled = $5, last_verified_at = NOW()
       WHERE purchase_token_sha256 = $1
       RETURNING firebase_uid`,
      [tokenHash, verification.productId, verification.entitlement, verification.expiryTime, verification.autoRenewEnabled]
    );
    return result.rowCount === 1;
  }

  async close() {
    await this.pool.end();
  }
}

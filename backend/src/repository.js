import { createHash } from "node:crypto";

export function hashPurchaseToken(purchaseToken) {
  return createHash("sha256").update(purchaseToken, "utf8").digest("hex");
}

export class PurchaseOwnershipRepository {
  constructor(pool) {
    this.pool = pool;
  }

  async claimOrUpdate({ purchaseToken, firebaseUid, verification }) {
    const tokenHash = hashPurchaseToken(purchaseToken);
    const client = await this.pool.connect();
    try {
      await client.query("BEGIN");
      const result = await client.query(
        `INSERT INTO play_purchase_ownership
          (purchase_token_sha256, firebase_uid, product_id, entitlement, expiry_time, auto_renew_enabled, last_verified_at)
         VALUES ($1, $2, $3, $4, $5, $6, NOW())
         ON CONFLICT (purchase_token_sha256) DO UPDATE SET
           product_id = EXCLUDED.product_id,
           entitlement = EXCLUDED.entitlement,
           expiry_time = EXCLUDED.expiry_time,
           auto_renew_enabled = EXCLUDED.auto_renew_enabled,
           last_verified_at = NOW()
         WHERE play_purchase_ownership.firebase_uid = EXCLUDED.firebase_uid
         RETURNING firebase_uid`,
        [
          tokenHash,
          firebaseUid,
          verification.productId,
          verification.entitlement,
          verification.expiryTime,
          verification.autoRenewEnabled
        ]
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

  async close() {
    await this.pool.end();
  }
}

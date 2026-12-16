import test from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { Pool } from "pg";
import { PurchaseOwnershipRepository, hashPurchaseToken } from "../src/repository.js";

const databaseUrl = process.env.DATABASE_URL;
const encryptionKey = Buffer.alloc(32, 7).toString("base64");
const verification = {
  productId: "primordiasyn_subscription",
  entitlement: "ACTIVE",
  expiryTime: "2027-01-01T00:00:00.000Z",
  autoRenewEnabled: true
};

test("PostgreSQL purchase ownership persists claims, encryption and UID isolation", {
  skip: !databaseUrl ? "DATABASE_URL is not configured; PostgreSQL integration test skipped." : false
}, async () => {
  const pool = new Pool({ connectionString: databaseUrl, max: 4 });
  const repository = new PurchaseOwnershipRepository(pool, { encryptionKey });
  try {
    for (const migration of ["001_play_purchase_ownership.sql", "002_purchase_token_security.sql", "003_rtdn_event_ledger.sql"]) {
      const sql = await readFile(new URL(`../db/${migration}`, import.meta.url), "utf8");
      await pool.query(sql);
    }
    await pool.query("TRUNCATE TABLE play_rtdn_event_ledger, play_purchase_ownership");

    assert.equal(await repository.claimOrUpdate({
      purchaseToken: "integration-token-a",
      firebaseUid: "firebase-user-a",
      verification
    }), true);

    assert.equal(
      await repository.findPurchaseTokenForNotification("integration-token-a"),
      "integration-token-a"
    );

    assert.equal(await repository.claimOrUpdate({
      purchaseToken: "integration-token-a",
      firebaseUid: "firebase-user-b",
      verification
    }), false);

    assert.equal(await repository.claimOrUpdate({
      purchaseToken: "integration-token-b",
      linkedPurchaseToken: "integration-token-a",
      firebaseUid: "firebase-user-a",
      verification
    }), true);

    assert.equal(await repository.claimOrUpdate({
      purchaseToken: "integration-token-c",
      linkedPurchaseToken: "integration-token-a",
      firebaseUid: "firebase-user-a",
      verification
    }), false, "a predecessor token cannot be linked to two replacements");

    assert.equal(await repository.claimOrUpdate({
      purchaseToken: "integration-token-a",
      linkedPurchaseToken: "integration-token-b",
      firebaseUid: "firebase-user-a",
      verification
    }), false, "a purchase token chain cannot contain a cycle");

    // Google may first report a replacement whose predecessor is not yet
    // present in our ledger. A later claim of that predecessor must inherit
    // the descendant's account ownership.
    assert.equal(await repository.claimOrUpdate({
      purchaseToken: "integration-child-first",
      linkedPurchaseToken: "integration-parent-late",
      firebaseUid: "firebase-user-a",
      verification
    }), true);
    assert.equal(await repository.claimOrUpdate({
      purchaseToken: "integration-parent-late",
      firebaseUid: "firebase-user-b",
      verification
    }), false, "a late predecessor claim cannot split a chain across accounts");
    assert.equal(await repository.claimOrUpdate({
      purchaseToken: "integration-parent-late",
      firebaseUid: "firebase-user-a",
      verification
    }), true, "the descendant owner may claim the late predecessor");

    const stored = await pool.query(
      "SELECT purchase_token_sha256, token_ciphertext FROM play_purchase_ownership WHERE purchase_token_sha256 = $1",
      [hashPurchaseToken("integration-token-a")]
    );
    assert.equal(stored.rowCount, 1);
    assert.notEqual(stored.rows[0].token_ciphertext, "integration-token-a");

    assert.equal(await repository.markExpiredFromNotification("integration-token-b"), true);
    const expiredRow = await pool.query(
      "SELECT entitlement, auto_renew_enabled FROM play_purchase_ownership WHERE purchase_token_sha256 = $1",
      [hashPurchaseToken("integration-token-b")]
    );
    assert.equal(expiredRow.rows[0].entitlement, "EXPIRED");
    assert.equal(expiredRow.rows[0].auto_renew_enabled, false);

    assert.equal(await repository.beginRtdnEvent({
      messageId: "integration-rtdn-1",
      purchaseToken: "integration-token-a"
    }), "CLAIMED");
    assert.equal(await repository.beginRtdnEvent({
      messageId: "integration-rtdn-1",
      purchaseToken: "integration-token-a"
    }), "IN_PROGRESS");
    assert.equal(await repository.completeRtdnEvent("integration-rtdn-1"), true);
    assert.equal(await repository.beginRtdnEvent({
      messageId: "integration-rtdn-1",
      purchaseToken: "integration-token-a"
    }), "DUPLICATE");
    assert.equal(await repository.beginRtdnEvent({
      messageId: "integration-rtdn-1",
      purchaseToken: "different-token"
    }), "CONFLICT");

    assert.equal(await repository.beginRtdnEvent({
      messageId: "integration-rtdn-retry",
      purchaseToken: "integration-token-a"
    }), "CLAIMED");
    await repository.failRtdnEvent("integration-rtdn-retry", "TEMPORARY_PLAY_API_FAILURE");
    assert.equal(await repository.beginRtdnEvent({
      messageId: "integration-rtdn-retry",
      purchaseToken: "integration-token-a"
    }), "CLAIMED", "a failed RTDN event can be retried");
    const retryRow = await pool.query(
      "SELECT attempts, processing_status, last_error_code FROM play_rtdn_event_ledger WHERE message_id = $1",
      ["integration-rtdn-retry"]
    );
    assert.equal(retryRow.rows[0].attempts, 2);
    assert.equal(retryRow.rows[0].processing_status, "PROCESSING");
    assert.equal(retryRow.rows[0].last_error_code, null);

    assert.equal(await repository.beginRtdnEvent({
      messageId: "integration-rtdn-stale",
      purchaseToken: "integration-token-a"
    }), "CLAIMED");
    await pool.query(
      "UPDATE play_rtdn_event_ledger SET updated_at = NOW() - INTERVAL '6 minutes' WHERE message_id = $1",
      ["integration-rtdn-stale"]
    );
    assert.equal(await repository.beginRtdnEvent({
      messageId: "integration-rtdn-stale",
      purchaseToken: "integration-token-a"
    }), "CLAIMED", "stale PROCESSING events can be reclaimed after worker interruption");
    const staleRow = await pool.query(
      "SELECT attempts, processing_status FROM play_rtdn_event_ledger WHERE message_id = $1",
      ["integration-rtdn-stale"]
    );
    assert.equal(staleRow.rows[0].attempts, 2);
    assert.equal(staleRow.rows[0].processing_status, "PROCESSING");

    // Multiple Pub/Sub deliveries for the same message can arrive at once.
    // PostgreSQL row locking must allow exactly one worker to claim it.
    const concurrentClaims = await Promise.all(
      Array.from({ length: 8 }, () => repository.beginRtdnEvent({
        messageId: "integration-rtdn-concurrent",
        purchaseToken: "integration-token-a"
      }))
    );
    assert.equal(concurrentClaims.filter((state) => state === "CLAIMED").length, 1);
    assert.equal(concurrentClaims.filter((state) => state === "IN_PROGRESS").length, 7);
  } finally {
    await pool.query("TRUNCATE TABLE play_rtdn_event_ledger, play_purchase_ownership").catch(() => {});
    await pool.end();
  }
});

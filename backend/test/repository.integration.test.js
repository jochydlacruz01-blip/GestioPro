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
    for (const migration of ["001_play_purchase_ownership.sql", "002_purchase_token_security.sql", "003_rtdn_event_ledger.sql", "004_rtdn_lease_fencing.sql", "005_billing_rate_limits.sql"]) {
      const sql = await readFile(new URL(`../db/${migration}`, import.meta.url), "utf8");
      await pool.query(sql);
    }
    await pool.query("TRUNCATE TABLE billing_rate_limit_buckets, play_rtdn_event_ledger, play_purchase_ownership");

    const ipBucketOne = await repository.consumeRateLimit("integration-test-ip", 2, 60);
    const ipBucketTwo = await repository.consumeRateLimit("integration-test-ip", 2, 60);
    const ipBucketThree = await repository.consumeRateLimit("integration-test-ip", 2, 60);
    assert.equal(ipBucketOne.allowed, true);
    assert.equal(ipBucketTwo.allowed, true);
    assert.equal(ipBucketThree.allowed, false);
    assert.equal(ipBucketThree.remaining, 0);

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

    // Race a child-first claim against a late predecessor claim from another
    // account. Transaction-scoped advisory locks must serialize both graph
    // observations so exactly one account can own the connected chain.
    const competingClaims = await Promise.all([
      repository.claimOrUpdate({
        purchaseToken: "integration-race-child",
        linkedPurchaseToken: "integration-race-parent",
        firebaseUid: "firebase-race-a",
        verification
      }),
      repository.claimOrUpdate({
        purchaseToken: "integration-race-parent",
        firebaseUid: "firebase-race-b",
        verification
      })
    ]);
    assert.equal(competingClaims.filter(Boolean).length, 1);
    const racedRows = await pool.query(
      "SELECT firebase_uid FROM play_purchase_ownership WHERE purchase_token_sha256 IN ($1, $2)",
      [hashPurchaseToken("integration-race-child"), hashPurchaseToken("integration-race-parent")]
    );
    assert.equal(new Set(racedRows.rows.map((row) => row.firebase_uid)).size, 1,
      "concurrent predecessor/child claims cannot split ownership across accounts");

    const stored = await pool.query(
      "SELECT purchase_token_sha256, token_ciphertext FROM play_purchase_ownership WHERE purchase_token_sha256 = $1",
      [hashPurchaseToken("integration-token-a")]
    );
    assert.equal(stored.rowCount, 1);
    assert.notEqual(stored.rows[0].token_ciphertext, "integration-token-a");

    const expiryLease = await repository.beginRtdnEvent({ messageId: "integration-expiry", purchaseToken: "integration-token-b" });
    assert.equal(await repository.markExpiredFromNotification("integration-token-b", {
      messageId: "integration-expiry", leaseGeneration: expiryLease.leaseGeneration
    }), true);
    assert.equal(await repository.completeRtdnEvent("integration-expiry", expiryLease.leaseGeneration), true);
    const expiredRow = await pool.query(
      "SELECT entitlement, auto_renew_enabled FROM play_purchase_ownership WHERE purchase_token_sha256 = $1",
      [hashPurchaseToken("integration-token-b")]
    );
    assert.equal(expiredRow.rows[0].entitlement, "EXPIRED");
    assert.equal(expiredRow.rows[0].auto_renew_enabled, false);

    const initialLease = await repository.beginRtdnEvent({
      messageId: "integration-rtdn-1",
      purchaseToken: "integration-token-a"
    });
    assert.equal(initialLease.status, "CLAIMED");
    const inProgressState = await repository.beginRtdnEvent({
      messageId: "integration-rtdn-1",
      purchaseToken: "integration-token-a"
    });
    assert.equal(inProgressState.status, "IN_PROGRESS");
    assert.equal(await repository.completeRtdnEvent("integration-rtdn-1", initialLease.leaseGeneration), true);
    const duplicateState = await repository.beginRtdnEvent({
      messageId: "integration-rtdn-1",
      purchaseToken: "integration-token-a"
    });
    assert.equal(duplicateState.status, "DUPLICATE");
    const conflictState = await repository.beginRtdnEvent({
      messageId: "integration-rtdn-1",
      purchaseToken: "different-token"
    });
    assert.equal(conflictState.status, "CONFLICT");

    const retryLease = await repository.beginRtdnEvent({
      messageId: "integration-rtdn-retry",
      purchaseToken: "integration-token-a"
    });
    await repository.failRtdnEvent("integration-rtdn-retry", retryLease.leaseGeneration, "TEMPORARY_PLAY_API_FAILURE");
    const retriedLease = await repository.beginRtdnEvent({
      messageId: "integration-rtdn-retry",
      purchaseToken: "integration-token-a"
    });
    assert.equal(retriedLease.status, "CLAIMED", "a failed RTDN event can be retried");
    const retryRow = await pool.query(
      "SELECT attempts, processing_status, last_error_code FROM play_rtdn_event_ledger WHERE message_id = $1",
      ["integration-rtdn-retry"]
    );
    assert.equal(retryRow.rows[0].attempts, 2);
    assert.equal(retryRow.rows[0].processing_status, "PROCESSING");
    assert.equal(retryRow.rows[0].last_error_code, null);

    // A reclaimed event increments its fencing generation. The previous worker
    // can no longer update entitlement state, complete, or fail the new lease.
    const staleLeaseA = await repository.beginRtdnEvent({
      messageId: "integration-rtdn-stale",
      purchaseToken: "integration-token-a"
    });
    await pool.query(
      "UPDATE play_rtdn_event_ledger SET updated_at = NOW() - INTERVAL '6 minutes' WHERE message_id = $1",
      ["integration-rtdn-stale"]
    );
    const staleLeaseB = await repository.beginRtdnEvent({
      messageId: "integration-rtdn-stale",
      purchaseToken: "integration-token-a"
    });
    assert.equal(staleLeaseB.status, "CLAIMED");
    assert.equal(Number(staleLeaseB.leaseGeneration), Number(staleLeaseA.leaseGeneration) + 1);
    assert.equal(await repository.updateFromNotification({
      purchaseToken: "integration-token-a",
      verification: { ...verification, entitlement: "EXPIRED" },
      messageId: "integration-rtdn-stale",
      leaseGeneration: staleLeaseA.leaseGeneration
    }), false, "stale worker cannot update entitlement");
    assert.equal(await repository.completeRtdnEvent("integration-rtdn-stale", staleLeaseA.leaseGeneration), false);
    await repository.failRtdnEvent("integration-rtdn-stale", staleLeaseA.leaseGeneration, "STALE_WORKER");
    const stillProcessing = await pool.query(
      "SELECT processing_status, lease_generation, last_error_code FROM play_rtdn_event_ledger WHERE message_id = $1",
      ["integration-rtdn-stale"]
    );
    assert.equal(stillProcessing.rows[0].processing_status, "PROCESSING");
    assert.equal(Number(stillProcessing.rows[0].lease_generation), Number(staleLeaseB.leaseGeneration));
    assert.equal(stillProcessing.rows[0].last_error_code, null);
    assert.equal(await repository.updateFromNotification({
      purchaseToken: "integration-token-a",
      verification,
      messageId: "integration-rtdn-stale",
      leaseGeneration: staleLeaseB.leaseGeneration
    }), true, "current worker may update entitlement");
    assert.equal(await repository.completeRtdnEvent("integration-rtdn-stale", staleLeaseB.leaseGeneration), true);

    // Multiple Pub/Sub deliveries for the same message can arrive at once.
    // PostgreSQL row locking must allow exactly one worker to claim it.
    const concurrentClaims = await Promise.all(
      Array.from({ length: 8 }, () => repository.beginRtdnEvent({
        messageId: "integration-rtdn-concurrent",
        purchaseToken: "integration-token-a"
      }))
    );
    assert.equal(concurrentClaims.filter((claim) => claim.status === "CLAIMED").length, 1);
    assert.equal(concurrentClaims.filter((claim) => claim.status === "IN_PROGRESS").length, 7);
  } finally {
    await pool.query("TRUNCATE TABLE billing_rate_limit_buckets, play_rtdn_event_ledger, play_purchase_ownership").catch(() => {});
    await pool.end();
  }
});

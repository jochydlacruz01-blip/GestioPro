import test from "node:test";
import assert from "node:assert/strict";
import { PurchaseOwnershipRepository, hashPurchaseToken } from "../src/repository.js";

const encryptionKey = Buffer.alloc(32, 9).toString("base64");
const verification = {
  productId: "primordiasyn_subscription",
  entitlement: "ACTIVE",
  expiryTime: "2027-01-01T00:00:00.000Z",
  autoRenewEnabled: true
};

function fakePool({ linkedOwner = null, insertRows = 1 } = {}) {
  const statements = [];
  const client = {
    async query(sql, values = []) {
      statements.push({ sql, values });
      if (sql.includes("SELECT firebase_uid")) {
        return linkedOwner ? { rowCount: 1, rows: [{ firebase_uid: linkedOwner }] } : { rowCount: 0, rows: [] };
      }
      if (sql.includes("INSERT INTO play_purchase_ownership")) {
        return { rowCount: insertRows, rows: insertRows ? [{ firebase_uid: "user-a" }] : [] };
      }
      return { rowCount: 0, rows: [] };
    },
    release() {}
  };
  return {
    statements,
    async connect() { return client; },
    async query(sql, values) { return client.query(sql, values); },
    async end() {}
  };
}

test("replacement token cannot be claimed by a different Firebase UID", async () => {
  const pool = fakePool({ linkedOwner: "user-b" });
  const repository = new PurchaseOwnershipRepository(pool, { encryptionKey });
  const result = await repository.claimOrUpdate({
    purchaseToken: "new-token",
    linkedPurchaseToken: "old-token",
    firebaseUid: "user-a",
    verification
  });
  assert.equal(result, false);
  assert.equal(pool.statements.some((item) => item.sql.includes("INSERT INTO")), false);
  assert.equal(pool.statements.at(-1).sql, "COMMIT");
});

test("replacement token may be claimed by the same Firebase UID", async () => {
  const pool = fakePool({ linkedOwner: "user-a" });
  const repository = new PurchaseOwnershipRepository(pool, { encryptionKey });
  const result = await repository.claimOrUpdate({
    purchaseToken: "new-token",
    linkedPurchaseToken: "old-token",
    firebaseUid: "user-a",
    verification
  });
  assert.equal(result, true);
  const insert = pool.statements.find((item) => item.sql.includes("INSERT INTO"));
  assert.equal(insert.values[10], hashPurchaseToken("old-token"));
});

test("first claim without a linked token remains supported", async () => {
  const pool = fakePool();
  const repository = new PurchaseOwnershipRepository(pool, { encryptionKey });
  const result = await repository.claimOrUpdate({
    purchaseToken: "first-token",
    firebaseUid: "user-a",
    verification
  });
  assert.equal(result, true);
  const insert = pool.statements.find((item) => item.sql.includes("INSERT INTO"));
  assert.equal(insert.values[10], null);
});

test("legacy purchase row without encrypted token is safely treated as unclaimed by RTDN", async () => {
  const pool = {
    async query() {
      return {
        rowCount: 1,
        rows: [{ token_ciphertext: null, token_iv: null, token_auth_tag: null, token_key_version: null }]
      };
    },
    async end() {}
  };
  const repository = new PurchaseOwnershipRepository(pool, { encryptionKey });
  assert.equal(await repository.findPurchaseTokenForNotification("legacy-token"), null);
});

test("purchase token cannot link to itself", async () => {
  const pool = fakePool();
  const repository = new PurchaseOwnershipRepository(pool, { encryptionKey });
  const result = await repository.claimOrUpdate({
    purchaseToken: "same-token",
    linkedPurchaseToken: "same-token",
    firebaseUid: "user-a",
    verification
  });
  assert.equal(result, false);
  assert.equal(pool.statements.length, 0);
});

test("purchase claim requires a non-empty token and authenticated UID", async () => {
  const pool = fakePool();
  const repository = new PurchaseOwnershipRepository(pool, { encryptionKey });
  await assert.rejects(
    repository.claimOrUpdate({ purchaseToken: "", firebaseUid: "user-a", verification }),
    TypeError
  );
  await assert.rejects(
    repository.claimOrUpdate({ purchaseToken: "token", firebaseUid: "", verification }),
    TypeError
  );
  assert.equal(pool.statements.length, 0);
});

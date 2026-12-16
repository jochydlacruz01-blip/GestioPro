import test from "node:test";
import assert from "node:assert/strict";
import { postgresPoolOptions, playApiTimeoutMs } from "../src/resource-limits.js";

test("PostgreSQL pool has bounded connection, query and idle transaction resources", () => {
  assert.deepEqual(postgresPoolOptions({}), {
    max: 10, min: 0, idleTimeoutMillis: 30000, connectionTimeoutMillis: 5000,
    query_timeout: 15000, statement_timeout: 15000,
    idle_in_transaction_session_timeout: 10000, maxUses: 7500
  });
  const configured = postgresPoolOptions({ PG_POOL_MAX: "4", PG_QUERY_TIMEOUT_MS: "8000" });
  assert.equal(configured.max, 4);
  assert.equal(configured.query_timeout, 8000);
});

test("resource settings reject invalid and unsafe limits", () => {
  for (const env of [
    { PG_POOL_MAX: "0" }, { PG_POOL_MAX: "1000" },
    { PG_QUERY_TIMEOUT_MS: "nope" }, { PG_IDLE_TIMEOUT_MS: "20" },
    { PG_STATEMENT_TIMEOUT_MS: "60000" }, { PG_IDLE_TRANSACTION_TIMEOUT_MS: "-1" }
  ]) assert.throws(() => postgresPoolOptions(env));
  assert.throws(() => playApiTimeoutMs({ PLAY_API_TIMEOUT_MS: "0" }));
  assert.throws(() => playApiTimeoutMs({ PLAY_API_TIMEOUT_MS: "60000" }));
});

test("Google Play API timeout defaults to ten seconds and accepts safe override", () => {
  assert.equal(playApiTimeoutMs({}), 10000);
  assert.equal(playApiTimeoutMs({ PLAY_API_TIMEOUT_MS: "12000" }), 12000);
});

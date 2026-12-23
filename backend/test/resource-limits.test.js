import test from "node:test";
import assert from "node:assert/strict";
import { postgresPoolOptions, playApiTimeoutMs } from "../src/resource-limits.js";

test("resource limits expose bounded conservative defaults", () => {
  assert.deepEqual(postgresPoolOptions({}), {
    max: 10,
    min: 0,
    idleTimeoutMillis: 30000,
    connectionTimeoutMillis: 5000,
    query_timeout: 15000,
    statement_timeout: 15000,
    idle_in_transaction_session_timeout: 10000,
    maxUses: 7500
  });
  assert.equal(playApiTimeoutMs({}), 10000);
});

test("resource limits accept configured values inside documented bounds", () => {
  const options = postgresPoolOptions({
    PG_POOL_MAX: "15",
    PG_CONNECTION_TIMEOUT_MS: "8000",
    PG_IDLE_TIMEOUT_MS: "60000",
    PG_QUERY_TIMEOUT_MS: "12000",
    PG_STATEMENT_TIMEOUT_MS: "14000",
    PG_IDLE_TRANSACTION_TIMEOUT_MS: "9000"
  });
  assert.equal(options.max, 15);
  assert.equal(options.connectionTimeoutMillis, 8000);
  assert.equal(options.idleTimeoutMillis, 60000);
  assert.equal(options.query_timeout, 12000);
  assert.equal(options.statement_timeout, 14000);
  assert.equal(options.idle_in_transaction_session_timeout, 9000);
  assert.equal(playApiTimeoutMs({ PLAY_API_TIMEOUT_MS: "20000" }), 20000);
});

test("resource limits reject malformed, fractional, and out-of-range configuration", () => {
  for (const value of ["abc", "1.5", "-1", "0", "21", "999999999999999999999"]) {
    assert.throws(() => postgresPoolOptions({ PG_POOL_MAX: value }), /PG_POOL_MAX/);
  }
  for (const value of ["abc", "999", "30001"]) {
    assert.throws(() => playApiTimeoutMs({ PLAY_API_TIMEOUT_MS: value }), /PLAY_API_TIMEOUT_MS/);
  }
});

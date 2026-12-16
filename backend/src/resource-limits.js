const DEFAULTS = Object.freeze({
  PG_POOL_MAX: 10,
  PG_CONNECTION_TIMEOUT_MS: 5000,
  PG_IDLE_TIMEOUT_MS: 30000,
  PG_QUERY_TIMEOUT_MS: 15000,
  PG_STATEMENT_TIMEOUT_MS: 15000,
  PG_IDLE_TRANSACTION_TIMEOUT_MS: 10000,
  PLAY_API_TIMEOUT_MS: 10000
});

function boundedInteger(env, name, { min, max }) {
  const raw = env[name];
  if (raw === undefined || raw === "") return DEFAULTS[name];
  if (!/^[0-9]+$/.test(String(raw))) throw new Error(`${name} must be an integer between ${min} and ${max}.`);
  const value = Number(raw);
  if (!Number.isSafeInteger(value) || value < min || value > max) {
    throw new Error(`${name} must be an integer between ${min} and ${max}.`);
  }
  return value;
}

export function postgresPoolOptions(env = process.env) {
  return {
    max: boundedInteger(env, "PG_POOL_MAX", { min: 1, max: 20 }),
    min: 0,
    idleTimeoutMillis: boundedInteger(env, "PG_IDLE_TIMEOUT_MS", { min: 1000, max: 120000 }),
    connectionTimeoutMillis: boundedInteger(env, "PG_CONNECTION_TIMEOUT_MS", { min: 1000, max: 30000 }),
    query_timeout: boundedInteger(env, "PG_QUERY_TIMEOUT_MS", { min: 1000, max: 30000 }),
    statement_timeout: boundedInteger(env, "PG_STATEMENT_TIMEOUT_MS", { min: 1000, max: 30000 }),
    idle_in_transaction_session_timeout: boundedInteger(env, "PG_IDLE_TRANSACTION_TIMEOUT_MS", { min: 1000, max: 30000 }),
    maxUses: 7500
  };
}

export function playApiTimeoutMs(env = process.env) {
  return boundedInteger(env, "PLAY_API_TIMEOUT_MS", { min: 1000, max: 30000 });
}

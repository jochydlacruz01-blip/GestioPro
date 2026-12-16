CREATE TABLE IF NOT EXISTS billing_rate_limit_buckets (
  key_hash CHAR(64) PRIMARY KEY,
  window_epoch BIGINT NOT NULL,
  request_count INTEGER NOT NULL CHECK (request_count > 0)
);

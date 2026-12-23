CREATE TABLE IF NOT EXISTS play_purchase_ownership (
  purchase_token_sha256 CHAR(64) PRIMARY KEY,
  firebase_uid TEXT NOT NULL,
  product_id TEXT NOT NULL CHECK (product_id = 'primordiasyn_subscription'),
  entitlement TEXT NOT NULL CHECK (entitlement IN (
    'ACTIVE', 'CANCELLED_UNTIL_EXPIRY', 'GRACE_PERIOD', 'ON_HOLD',
    'PAUSED', 'EXPIRED', 'PENDING', 'REVOKED', 'UNKNOWN'
  )),
  expiry_time TIMESTAMPTZ NULL,
  auto_renew_enabled BOOLEAN NULL,
  last_verified_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_play_purchase_owner_uid
  ON play_purchase_ownership (firebase_uid);

CREATE INDEX IF NOT EXISTS idx_play_purchase_expiry
  ON play_purchase_ownership (expiry_time);

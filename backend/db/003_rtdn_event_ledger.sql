CREATE TABLE IF NOT EXISTS play_rtdn_event_ledger (
  message_id TEXT PRIMARY KEY,
  purchase_token_sha256 CHAR(64) NOT NULL,
  processing_status TEXT NOT NULL CHECK (processing_status IN ('PROCESSING', 'PROCESSED', 'FAILED')),
  attempts INTEGER NOT NULL DEFAULT 1 CHECK (attempts > 0),
  received_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  processed_at TIMESTAMPTZ,
  last_error_code TEXT
);

CREATE INDEX IF NOT EXISTS idx_play_rtdn_event_status_updated
  ON play_rtdn_event_ledger (processing_status, updated_at);

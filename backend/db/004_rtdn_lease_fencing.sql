ALTER TABLE play_rtdn_event_ledger
  ADD COLUMN IF NOT EXISTS lease_generation BIGINT NOT NULL DEFAULT 1
  CHECK (lease_generation > 0);

ALTER TABLE play_purchase_ownership
  ADD COLUMN IF NOT EXISTS token_ciphertext TEXT,
  ADD COLUMN IF NOT EXISTS token_iv TEXT,
  ADD COLUMN IF NOT EXISTS token_auth_tag TEXT,
  ADD COLUMN IF NOT EXISTS token_key_version SMALLINT;

-- Pre-migration records cannot be reconciled by RTDN until the owner verifies
-- the purchase again. Never fabricate or backfill a purchase token.

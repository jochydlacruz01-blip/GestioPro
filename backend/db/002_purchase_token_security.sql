ALTER TABLE play_purchase_ownership
  ADD COLUMN IF NOT EXISTS token_ciphertext TEXT,
  ADD COLUMN IF NOT EXISTS token_iv TEXT,
  ADD COLUMN IF NOT EXISTS token_auth_tag TEXT,
  ADD COLUMN IF NOT EXISTS token_key_version SMALLINT,
  ADD COLUMN IF NOT EXISTS linked_purchase_token_sha256 CHAR(64);

CREATE UNIQUE INDEX IF NOT EXISTS idx_play_purchase_linked_token_unique
  ON play_purchase_ownership (linked_purchase_token_sha256)
  WHERE linked_purchase_token_sha256 IS NOT NULL;

-- Existing rows without encrypted tokens cannot be reconciled by RTDN until
-- the customer completes a fresh authenticated purchase verification.
-- Never fabricate or backfill purchase tokens.

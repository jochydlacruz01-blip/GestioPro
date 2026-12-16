import { createCipheriv, createDecipheriv, randomBytes } from "node:crypto";

function keyFromBase64(encoded) {
  if (typeof encoded !== "string") throw new Error("A purchase-token encryption key is required.");
  const key = Buffer.from(encoded, "base64");
  if (key.length !== 32 || key.toString("base64") !== encoded) {
    throw new Error("Purchase-token encryption key must be canonical base64 encoding of exactly 32 bytes.");
  }
  return key;
}

function normalizeKeyring(configuration) {
  if (typeof configuration === "string") {
    return { activeVersion: 1, keys: new Map([[1, keyFromBase64(configuration)]]) };
  }
  if (!configuration || !Number.isSafeInteger(configuration.activeVersion) ||
      !(configuration.keys instanceof Map) || !configuration.keys.has(configuration.activeVersion)) {
    throw new Error("A valid active purchase-token encryption key version is required.");
  }
  const keys = new Map();
  for (const [version, encoded] of configuration.keys) {
    if (!Number.isSafeInteger(version) || version < 1) throw new Error("Invalid purchase-token key version.");
    keys.set(version, keyFromBase64(encoded));
  }
  return { activeVersion: configuration.activeVersion, keys };
}

export function loadPurchaseTokenKeyring(env = process.env) {
  const json = env.PURCHASE_TOKEN_ENCRYPTION_KEYS_JSON;
  if (!json) {
    return normalizeKeyring(env.PURCHASE_TOKEN_ENCRYPTION_KEY_B64);
  }
  let parsed;
  try { parsed = JSON.parse(json); } catch { throw new Error("PURCHASE_TOKEN_ENCRYPTION_KEYS_JSON must be valid JSON."); }
  if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
    throw new Error("PURCHASE_TOKEN_ENCRYPTION_KEYS_JSON must be an object keyed by version.");
  }
  const keys = new Map();
  for (const [versionText, encoded] of Object.entries(parsed)) {
    if (!/^[1-9][0-9]*$/.test(versionText)) throw new Error("Invalid purchase-token key version.");
    keys.set(Number(versionText), encoded);
  }
  const activeVersion = Number(env.PURCHASE_TOKEN_ENCRYPTION_ACTIVE_VERSION);
  if (!Number.isSafeInteger(activeVersion) || activeVersion < 1) {
    throw new Error("PURCHASE_TOKEN_ENCRYPTION_ACTIVE_VERSION is required when using a key ring.");
  }
  return normalizeKeyring({ activeVersion, keys });
}

export function encryptPurchaseToken(purchaseToken, configuration) {
  if (typeof purchaseToken !== "string" || purchaseToken.length === 0) {
    throw new TypeError("A non-empty purchase token is required.");
  }
  const keyring = normalizeKeyring(configuration);
  const iv = randomBytes(12);
  const cipher = createCipheriv("aes-256-gcm", keyring.keys.get(keyring.activeVersion), iv);
  const ciphertext = Buffer.concat([cipher.update(purchaseToken, "utf8"), cipher.final()]);
  return {
    ciphertext: ciphertext.toString("base64"),
    iv: iv.toString("base64"),
    authTag: cipher.getAuthTag().toString("base64"),
    keyVersion: keyring.activeVersion
  };
}

export function decryptPurchaseToken(encrypted, configuration) {
  const keyring = normalizeKeyring(configuration);
  if (!encrypted || !Number.isSafeInteger(encrypted.keyVersion) || !keyring.keys.has(encrypted.keyVersion)) {
    throw new Error("Unsupported purchase-token encryption key version.");
  }
  const iv = Buffer.from(encrypted.iv ?? "", "base64");
  const authTag = Buffer.from(encrypted.authTag ?? "", "base64");
  const ciphertext = Buffer.from(encrypted.ciphertext ?? "", "base64");
  if (iv.length !== 12 || authTag.length !== 16) throw new Error("Malformed encrypted purchase token.");
  const decipher = createDecipheriv("aes-256-gcm", keyring.keys.get(encrypted.keyVersion), iv);
  decipher.setAuthTag(authTag);
  return Buffer.concat([decipher.update(ciphertext), decipher.final()]).toString("utf8");
}

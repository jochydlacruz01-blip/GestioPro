import { createCipheriv, createDecipheriv, randomBytes } from "node:crypto";

function keyFromBase64(encoded) {
  if (typeof encoded !== "string") throw new Error("PURCHASE_TOKEN_ENCRYPTION_KEY_B64 is required.");
  const key = Buffer.from(encoded, "base64");
  if (key.length !== 32) throw new Error("Purchase-token encryption key must decode to exactly 32 bytes.");
  return key;
}

export function encryptPurchaseToken(purchaseToken, encodedKey) {
  const iv = randomBytes(12);
  const cipher = createCipheriv("aes-256-gcm", keyFromBase64(encodedKey), iv);
  const ciphertext = Buffer.concat([cipher.update(purchaseToken, "utf8"), cipher.final()]);
  return {
    ciphertext: ciphertext.toString("base64"),
    iv: iv.toString("base64"),
    authTag: cipher.getAuthTag().toString("base64"),
    keyVersion: 1
  };
}

export function decryptPurchaseToken(encrypted, encodedKey) {
  if (!encrypted || encrypted.keyVersion !== 1) throw new Error("Unsupported purchase-token encryption key version.");
  const decipher = createDecipheriv(
    "aes-256-gcm",
    keyFromBase64(encodedKey),
    Buffer.from(encrypted.iv, "base64")
  );
  decipher.setAuthTag(Buffer.from(encrypted.authTag, "base64"));
  return Buffer.concat([
    decipher.update(Buffer.from(encrypted.ciphertext, "base64")),
    decipher.final()
  ]).toString("utf8");
}

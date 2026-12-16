import test from "node:test";
import assert from "node:assert/strict";
import { encryptPurchaseToken, decryptPurchaseToken, loadPurchaseTokenKeyring } from "../src/token-crypto.js";

const keyV1 = Buffer.alloc(32, 7).toString("base64");
const keyV2 = Buffer.alloc(32, 9).toString("base64");

test("purchase token is encrypted and round-trips with AES-256-GCM", () => {
  const token = "play-purchase-token-sensitive";
  const encrypted = encryptPurchaseToken(token, keyV1);
  assert.notEqual(encrypted.ciphertext, Buffer.from(token).toString("base64"));
  assert.equal(decryptPurchaseToken(encrypted, keyV1), token);
});

test("tampered ciphertext is rejected", () => {
  const encrypted = encryptPurchaseToken("play-token", keyV1);
  encrypted.ciphertext = Buffer.from("tampered").toString("base64");
  assert.throws(() => decryptPurchaseToken(encrypted, keyV1));
});

test("invalid key length and non-canonical base64 are rejected", () => {
  assert.throws(() => encryptPurchaseToken("play-token", Buffer.alloc(8).toString("base64")), /32 bytes/);
  assert.throws(() => encryptPurchaseToken("play-token", "!!!!"), /32 bytes/);
});

test("key rotation encrypts with active version and decrypts retained older versions", () => {
  const oldRing = { activeVersion: 1, keys: new Map([[1, keyV1]]) };
  const oldCiphertext = encryptPurchaseToken("legacy-token", oldRing);
  const rotatedRing = { activeVersion: 2, keys: new Map([[1, keyV1], [2, keyV2]]) };
  const newCiphertext = encryptPurchaseToken("new-token", rotatedRing);
  assert.equal(oldCiphertext.keyVersion, 1);
  assert.equal(newCiphertext.keyVersion, 2);
  assert.equal(decryptPurchaseToken(oldCiphertext, rotatedRing), "legacy-token");
  assert.equal(decryptPurchaseToken(newCiphertext, rotatedRing), "new-token");
});

test("key ring environment requires a valid active key and preserves legacy single-key setup", () => {
  const legacy = loadPurchaseTokenKeyring({ PURCHASE_TOKEN_ENCRYPTION_KEY_B64: keyV1 });
  assert.equal(legacy.activeVersion, 1);
  const rotated = loadPurchaseTokenKeyring({
    PURCHASE_TOKEN_ENCRYPTION_KEYS_JSON: JSON.stringify({ "1": keyV1, "2": keyV2 }),
    PURCHASE_TOKEN_ENCRYPTION_ACTIVE_VERSION: "2"
  });
  assert.equal(rotated.activeVersion, 2);
  assert.throws(() => loadPurchaseTokenKeyring({
    PURCHASE_TOKEN_ENCRYPTION_KEYS_JSON: JSON.stringify({ "1": keyV1 })
  }), /ACTIVE_VERSION/);
  assert.throws(() => loadPurchaseTokenKeyring({
    PURCHASE_TOKEN_ENCRYPTION_KEYS_JSON: JSON.stringify({ "2": keyV2 }),
    PURCHASE_TOKEN_ENCRYPTION_ACTIVE_VERSION: "1"
  }), /active purchase-token encryption key version/);
});

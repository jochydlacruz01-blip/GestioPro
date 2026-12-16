import test from "node:test";
import assert from "node:assert/strict";
import { encryptPurchaseToken, decryptPurchaseToken } from "../src/token-crypto.js";

const key = Buffer.alloc(32, 7).toString("base64");

test("purchase token is encrypted and round-trips with AES-256-GCM", () => {
  const token = "play-purchase-token-sensitive";
  const encrypted = encryptPurchaseToken(token, key);
  assert.notEqual(encrypted.ciphertext, Buffer.from(token).toString("base64"));
  assert.equal(decryptPurchaseToken(encrypted, key), token);
});

test("tampered ciphertext is rejected", () => {
  const encrypted = encryptPurchaseToken("play-token", key);
  encrypted.ciphertext = Buffer.from("tampered").toString("base64");
  assert.throws(() => decryptPurchaseToken(encrypted, key));
});

test("invalid key length is rejected", () => {
  assert.throws(() => encryptPurchaseToken("play-token", Buffer.alloc(8).toString("base64")), /exactly 32 bytes/);
});

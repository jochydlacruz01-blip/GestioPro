const test = require("node:test");
const assert = require("node:assert/strict");
const { normalizeLicenseCode, hashLicenseCode, generateLicenseCode } = require("../license-code");

test("normalizes separators and case without changing the code", () => {
  assert.equal(normalizeLicenseCode("abcd-1234-efgh-5678-ijkl-9012-mnop"), "ABCD1234EFGH5678IJKL9012MNOP");
});

test("hashes the same normalized code consistently", () => {
  assert.equal(
    hashLicenseCode("abcd-1234-efgh-5678-ijkl-9012-mnop"),
    hashLicenseCode("ABCD1234EFGH5678IJKL9012MNOP")
  );
});

test("rejects missing and short activation codes", () => {
  assert.throws(() => normalizeLicenseCode(""));
  assert.throws(() => normalizeLicenseCode(null));
  assert.throws(() => normalizeLicenseCode("short"));
});

test("generates a high-entropy code in grouped display form", () => {
  const code = generateLicenseCode();
  assert.match(code, /^[A-F0-9]{4}(?:-[A-F0-9]{4}){7}$/);
  assert.equal(normalizeLicenseCode(code).length, 32);
});

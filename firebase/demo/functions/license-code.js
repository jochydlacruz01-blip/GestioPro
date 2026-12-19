const crypto = require("node:crypto");

function normalizeLicenseCode(value) {
  if (typeof value !== "string") {
    throw new TypeError("El código de activación es obligatorio.");
  }
  const normalized = value.toUpperCase().replace(/[^A-Z0-9]/g, "");
  if (normalized.length < 20 || normalized.length > 64) {
    throw new TypeError("El código de activación no tiene un formato válido.");
  }
  return normalized;
}

function hashLicenseCode(value) {
  const normalized = normalizeLicenseCode(value);
  return crypto.createHash("sha256").update(normalized, "utf8").digest("hex");
}

function generateLicenseCode() {
  const raw = crypto.randomBytes(16).toString("hex").toUpperCase();
  return raw.match(/.{1,4}/g).join("-");
}

module.exports = {
  normalizeLicenseCode,
  hashLicenseCode,
  generateLicenseCode
};

const { initializeApp, applicationDefault } = require("firebase-admin/app");
const { getFirestore, Timestamp } = require("firebase-admin/firestore");
const { generateLicenseCode, hashLicenseCode } = require("../license-code");

async function main() {
  const durationDays = Number(process.argv[2]);
  const validForDays = Number(process.argv[3] || "30");
  if (!Number.isInteger(durationDays) || durationDays < 1 || durationDays > 3650) {
    throw new Error("Uso: npm run issue-license -- <duracion-dias> [validez-del-codigo-en-dias]");
  }
  if (!Number.isInteger(validForDays) || validForDays < 1 || validForDays > 3650) {
    throw new Error("La validez del código debe estar entre 1 y 3650 días.");
  }

  initializeApp({ credential: applicationDefault() });
  const db = getFirestore();
  const code = generateLicenseCode();
  const codeHash = hashLicenseCode(code);
  const expiresAt = Timestamp.fromDate(new Date(Date.now() + validForDays * 86400000));

  await db.collection("demoLicenseCodes").doc(codeHash).create({
    status: "AVAILABLE",
    durationDays,
    createdAt: Timestamp.now(),
    expiresAt
  });

  // This is the only time the plaintext code is shown. Store and deliver it securely.
  process.stdout.write(code + "\n");
}

main().catch((error) => {
  process.stderr.write((error && error.message ? error.message : String(error)) + "\n");
  process.exitCode = 1;
});

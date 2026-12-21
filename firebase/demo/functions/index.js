const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue, Timestamp } = require("firebase-admin/firestore");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { hashLicenseCode } = require("./license-code");
const { isEntitlementActive, isSameRedeemedLicense, resolveFirstSignInTrial } = require("./license-policy");

initializeApp();

const db = getFirestore();
const REGION = "us-central1";
const DAY_MILLIS = 24 * 60 * 60 * 1000;
const remainingWholeDays = (expiresAtMillis, nowMillis = Date.now()) =>
  Math.max(0, Math.ceil((expiresAtMillis - nowMillis) / DAY_MILLIS));

exports.startDemoTrial = onCall(
  {
    region: REGION,
    enforceAppCheck: process.env.ENFORCE_APP_CHECK === "true"
  },
  async (request) => {
    if (!request.auth || !request.auth.uid) {
      throw new HttpsError("unauthenticated", "Inicia sesión con Google para comenzar la prueba.");
    }

    const uid = request.auth.uid;
    const entitlementRef = db.collection("demoEntitlements").doc(uid);

    try {
      return await db.runTransaction(async (transaction) => {
        const snapshot = await transaction.get(entitlementRef);
        const existing = snapshot.exists ? snapshot.data() : null;
        const decision = resolveFirstSignInTrial(existing, Date.now());

        if (decision.kind === "ACTIVE") {
          return {
            status: "ACTIVE",
            expiresAt: Timestamp.fromMillis(decision.expiresAtMillis).toDate().toISOString(),
            remainingDays: remainingWholeDays(decision.expiresAtMillis),
            durationDays: Number.isInteger(existing.durationDays) ? existing.durationDays : null,
            source: existing.source || "UNKNOWN",
            trialStarted: false
          };
        }

        if (decision.kind === "BLOCKED") {
          const expired = Boolean(existing && existing.status === "ACTIVE");
          return {
            status: expired ? "EXPIRED" : "INACTIVE",
            source: existing && typeof existing.source === "string" ? existing.source : "UNKNOWN",
            durationDays: existing && Number.isInteger(existing.durationDays) ? existing.durationDays : null,
            trialStarted: false
          };
        }

        const activatedAt = Timestamp.fromMillis(decision.activatedAtMillis);
        const expiresAt = Timestamp.fromMillis(decision.expiresAtMillis);
        transaction.set(entitlementRef, {
          product: "primordiasyn_demo",
          status: "ACTIVE",
          activatedAt,
          expiresAt,
          durationDays: 30,
          source: "FIRST_SIGN_IN_TRIAL",
          updatedAt: FieldValue.serverTimestamp()
        });

        return {
          status: "ACTIVE",
          expiresAt: expiresAt.toDate().toISOString(),
          remainingDays: remainingWholeDays(decision.expiresAtMillis),
          trialStarted: true,
          durationDays: 30,
          source: "FIRST_SIGN_IN_TRIAL"
        };
      });
    } catch (error) {
      if (error instanceof HttpsError) throw error;
      console.error("Demo trial initialization failed", error);
      throw new HttpsError("internal", "No se pudo iniciar la prueba gratuita. Inténtalo más tarde.");
    }
  }
);

exports.activateDemoLicense = onCall(
  {
    region: REGION,
    // Enable after the Android App Check provider is registered in Firebase.
    enforceAppCheck: process.env.ENFORCE_APP_CHECK === "true"
  },
  async (request) => {
    if (!request.auth || !request.auth.uid) {
      throw new HttpsError("unauthenticated", "Inicia sesión con Google antes de activar la Demo.");
    }

    let codeHash;
    try {
      codeHash = hashLicenseCode(request.data && request.data.code);
    } catch (_) {
      throw new HttpsError("invalid-argument", "Introduce un código de activación válido.");
    }

    const uid = request.auth.uid;
    const codeRef = db.collection("demoLicenseCodes").doc(codeHash);
    const entitlementRef = db.collection("demoEntitlements").doc(uid);

    try {
      return await db.runTransaction(async (transaction) => {
        const codeSnapshot = await transaction.get(codeRef);
        const entitlementSnapshot = await transaction.get(entitlementRef);

        if (!codeSnapshot.exists) {
          throw new HttpsError("not-found", "El código no existe o no es válido.");
        }

        const license = codeSnapshot.data();
        if (license.status === "REDEEMED") {
          if (license.redeemedBy === uid && entitlementSnapshot.exists) {
            const existing = entitlementSnapshot.data();
            if (
              !isEntitlementActive(existing, Date.now()) ||
              !isSameRedeemedLicense(existing, codeHash)
            ) {
              throw new HttpsError(
                "failed-precondition",
                "El código ya fue canjeado, pero la licencia asociada ya no está activa."
              );
            }
            const existingExpiryMillis = existing.expiresAt.toMillis();
            const existingExpiry = Timestamp.fromMillis(existingExpiryMillis);
            return {
              status: "ACTIVE",
              expiresAt: existingExpiry.toDate().toISOString(),
              remainingDays: remainingWholeDays(existingExpiryMillis),
              durationDays: Number.isInteger(existing.durationDays) ? existing.durationDays : null,
              source: existing.source || "UNKNOWN",
              alreadyActivated: true
            };
          }
          throw new HttpsError("already-exists", "Este código ya fue utilizado.");
        }

        if (license.status !== "AVAILABLE") {
          throw new HttpsError("failed-precondition", "Este código no está disponible.");
        }

        const now = Timestamp.now();
        if (license.expiresAt) {
          if (typeof license.expiresAt.toMillis !== "function") {
            throw new HttpsError("failed-precondition", "La fecha de validez del código no es válida.");
          }
          if (license.expiresAt.toMillis() <= now.toMillis()) {
            throw new HttpsError("deadline-exceeded", "El código de activación ha vencido.");
          }
        }

        const durationDays = Number(license.durationDays);
        if (!Number.isInteger(durationDays) || durationDays < 1 || durationDays > 3650) {
          throw new HttpsError("failed-precondition", "La licencia tiene una duración no válida.");
        }

        const expiresAt = Timestamp.fromMillis(now.toMillis() + durationDays * 24 * 60 * 60 * 1000);
        transaction.update(codeRef, {
          status: "REDEEMED",
          redeemedBy: uid,
          redeemedAt: FieldValue.serverTimestamp()
        });
        transaction.set(entitlementRef, {
          product: "primordiasyn_demo",
          status: "ACTIVE",
          activatedAt: FieldValue.serverTimestamp(),
          expiresAt,
          durationDays,
          source: "FIREBASE_DEMO_CODE",
          redeemedCodeHash: codeHash,
          updatedAt: FieldValue.serverTimestamp()
        });

        return {
          status: "ACTIVE",
          expiresAt: expiresAt.toDate().toISOString(),
          remainingDays: remainingWholeDays(expiresAt.toMillis()),
          durationDays,
          source: "FIREBASE_DEMO_CODE",
          alreadyActivated: false
        };
      });
    } catch (error) {
      if (error instanceof HttpsError) throw error;
      console.error("Demo license activation failed", error);
      throw new HttpsError("internal", "No se pudo completar la activación. Inténtalo más tarde.");
    }
  }
);

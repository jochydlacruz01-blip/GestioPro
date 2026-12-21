# PrimordiaSyn Demo — Firebase activation

This Firebase project area is deliberately separate from the Google Play subscription-verification backend under `/backend`.

## What is implemented here

- Callable Firebase Functions `startDemoTrial` and `activateDemoLicense`, both requiring a Firebase Authentication user. The first sign-in trial is created once for exactly 30 server-calculated days; an existing expired, revoked, or malformed entitlement never restarts it.
- One-time activation codes with 128 bits of random entropy. Only SHA-256 digests are stored in Firestore.
- Atomic redemption: a code can be consumed by one Firebase UID only. Replays are accepted only for the same still-active entitlement originally created by that exact code hash; a code cannot be used to revive or impersonate a different entitlement.
- Server-managed entitlement records with an explicit activation time and expiry.
- Firestore rules that allow a signed-in user to read only their own entitlement and deny all client writes to license and entitlement data.
- Android Google Credential Manager sign-in, activation UI, and an application-wide gate that blocks business database initialization until the signed-in Firebase UID has a server-verified active entitlement.
- Android Firebase App Check initialization using the Play Integrity provider for release builds.
- Mandatory server-source entitlement revalidation whenever the app returns to the foreground; a failed or unavailable verification closes the gate.
- Backend unit tests for code normalization, hashing, generation, fail-closed entitlement-expiry decisions, 30-day first-sign-in trial behavior, and redeemed-code ownership/replay checks.

## Important release gate

The Android startup/resume gate is now implemented in the isolated Demo branch. `MainActivity` does not initialize or expose the business database until Firebase Auth identifies the user and Firestore returns that UID's entitlement from the server with status `ACTIVE` and a future expiry. Missing Firebase configuration, sign-out, expired/malformed entitlement, or a failed server read all fail closed. The license monitor remains mounted while the app is open and repeats the server read on each foreground return. This is client-side app gating; sensitive server data must still be protected by server-side authorization.

The callable function currently defaults App Check enforcement to disabled so existing configured clients are not unexpectedly locked out. The function supports enabling enforcement with the Firebase Functions environment variable `ENFORCE_APP_CHECK=true`, but this must only be enabled after the Android App Check provider is integrated and the app is registered in Firebase Console. Use a Firebase Functions dotenv file (for example, `.env.<project-id>`, kept out of source control) to set the variable for deployment. Never commit App Check debug tokens or secrets.

## Firebase project setup

The Firebase project number previously identified for PrimordiaSyn is `204241204857`. A project number is not the Firebase project ID. Obtain the exact project ID from Firebase Console before deploying; do not substitute the project number.

From this directory, after an authorized Firebase CLI login and project selection:

```sh
npm --prefix functions install
firebase deploy --only firestore:rules,functions --project <FIREBASE_PROJECT_ID>
```

The deployment requires an authorized operator. This repository does not contain service-account credentials, OAuth client secrets, or a Firebase project alias. GitHub Actions runs syntax checks and unit tests only; it does not deploy Firebase.

## Issue a Demo activation code

Use an authorized Firebase Admin environment (for example, a secured workstation with Application Default Credentials):

```sh
cd functions
npm install
npm run issue-license -- 30 30
```

The first argument is the license duration in days; the second is how long the unused code remains redeemable. The raw code is printed once. Deliver it securely to the intended user and do not commit it, log it, or store it in source control.

## Remaining verification before release

1. Register the Android app and Play Integrity provider in Firebase Console, verify App Check tokens from a genuine signed installation, then enable `ENFORCE_APP_CHECK=true`. The Android provider initialization is implemented; Console registration and enforcement remain pending.
2. Register both Android application IDs (`com.gestiopro.app.sandbox` for QA and `com.gestiopro.app` for Release) in the same Firebase project, then update the protected CI `google-services.json` secret so both clients are present. Run Android CI and test Google sign-in, valid/invalid/reused/expired codes, UID ownership, expiry while backgrounded, offline behavior, sign-out, reinstall, and restore behavior.
3. Confirm the exact Firebase project ID and Android package/OAuth configuration for the intended release application.
4. Deploy rules and Functions only after explicit deployment authorization and successful tests.

No Google Play Billing product, trial, purchase token, or Play verification endpoint is used by this Firebase Demo activation flow.

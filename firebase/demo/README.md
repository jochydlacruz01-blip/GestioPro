# PrimordiaSyn Demo — Firebase activation

This Firebase project area is deliberately separate from the Google Play subscription-verification backend under `/backend`.

## What is implemented here

- Callable Firebase Function `activateDemoLicense`, requiring a Firebase Authentication user.
- One-time activation codes with 128 bits of random entropy. Only SHA-256 digests are stored in Firestore.
- Atomic redemption: a code can be consumed by one Firebase UID only.
- Server-managed entitlement records with an explicit activation time and expiry.
- Firestore rules that allow a signed-in user to read only their own entitlement and deny all client writes to license and entitlement data.
- Android Google Credential Manager sign-in and a settings card that submits activation codes and reads the signed-in user's entitlement.
- Backend unit tests for code normalization, hashing, generation, and fail-closed entitlement-expiry decisions.

## Important release gate

The Android settings card is **not yet an application-wide access gate**. The main activity does not yet require an active entitlement before opening the business database, and expiry is not yet rechecked as a mandatory startup/resume gate. Do not distribute this Demo build as license-protected until that integration and its Android tests are complete.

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

1. Complete the Android startup/resume access gate and fail closed when entitlement verification cannot complete.
2. Integrate Firebase App Check on Android, register the app and provider in Firebase Console, then enable `ENFORCE_APP_CHECK=true`.
3. Test Google sign-in, valid/invalid/reused/expired codes, UID ownership, expiry while backgrounded, offline behavior, sign-out, reinstall, and restore behavior.
4. Confirm the exact Firebase project ID and Android package/OAuth configuration for the intended release application.
5. Deploy rules and Functions only after explicit deployment authorization and successful tests.

No Google Play Billing product, trial, purchase token, or Play verification endpoint is used by this Firebase Demo activation flow.

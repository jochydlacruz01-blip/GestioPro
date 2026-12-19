# PrimordiaSyn Demo — Firebase activation

This Firebase project area is deliberately separate from the Google Play subscription-verification backend under `/backend`.

## What is implemented here

- A callable Firebase Function, `activateDemoLicense`, requiring a Firebase Authentication user.
- One-time activation codes with 128 bits of random entropy. Only SHA-256 digests are stored in Firestore.
- Atomic redemption: a code can be consumed by one Firebase UID only.
- Server-managed entitlement records with an explicit activation time and expiry.
- Firestore rules that allow a signed-in user to read only their own entitlement and deny all client writes to license and entitlement data.
- Unit tests for code normalization, hashing and generation.

This service does **not** unlock the Android app yet. The Android sign-in and activation UI must call this function and enforce the returned entitlement before Demo access can be considered active. No Firebase deployment is performed by GitHub Actions.

## Firebase project setup

The Firebase project number previously identified for PrimordiaSyn is `204241204857`. A project number is not the Firebase project ID. Obtain the exact project ID from Firebase Console before deploying; do not substitute the project number.

From this directory, after an authorized Firebase CLI login and project selection:

```sh
npm --prefix functions install
firebase deploy --only firestore:rules,functions --project <FIREBASE_PROJECT_ID>
```

The deployment requires an authorized operator. This repository does not contain service-account credentials, OAuth client secrets, or a Firebase project alias.

## Issue a Demo activation code

Use an authorized Firebase Admin environment (for example, a secured workstation with Application Default Credentials):

```sh
cd functions
npm install
node scripts/issue-license.js 30 30
```

The first argument is the license duration in days; the second is how long the unused code remains redeemable. The raw code is printed once. Deliver it securely to the intended user and do not commit it, log it, or store it in source control.

## Required Android integration still pending

1. Configure the Android app with the Firebase configuration file for the registered Demo package. Keep it out of source control.
2. Connect Credential Manager Google sign-in to Firebase Authentication.
3. Call `activateDemoLicense` with the entered code after sign-in.
4. Read the caller's `demoEntitlements/{uid}` document and enforce expiry/status on app startup and resume, failing closed when verification cannot be completed.
5. Configure Firebase App Check and enable enforcement for the callable function before distributing activation codes broadly.
6. Test sign-in, valid/invalid/reused/expired codes, UID ownership, offline behavior, sign-out, reinstall and restore behavior.

No Google Play Billing product, trial, purchase token, or Play verification endpoint is used by this Firebase Demo activation flow.

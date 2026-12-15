# PrimordiaSyn Play verification backend

This is an isolated Node.js service for the Demo branch. It is not deployed and does not enable subscriptions in the Android app.

## Implemented boundary

- Firebase Admin verifies the Firebase ID token, including revocation, and derives the owner from the verified UID.
- The request accepts only `purchaseToken`; package and product IDs are fixed server-side.
- Google Play Developer API `purchases.subscriptionsv2.get` is the source of purchase state.
- PostgreSQL stores a SHA-256 digest of the purchase token, never the raw token, and enforces one owner per token.
- Repeated verification by the same UID updates the existing row; a different UID cannot take ownership.
- Unknown and pending states fail closed. Read-only mode preserves business data access.
- A pending acknowledgement is sent to Google only after the product and subscription state have been checked.

## Required environment

- `DATABASE_URL`: PostgreSQL connection string with TLS enabled.
- `FIREBASE_PROJECT_ID`: Firebase project ID.
- `FIREBASE_SERVICE_ACCOUNT_JSON_B64`: optional base64-encoded Firebase Admin service-account JSON; otherwise use workload/application default credentials.
- `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON_B64`: base64-encoded service-account JSON with the minimum Google Play Developer API permissions.
- `PORT`: optional HTTP port (default 8080).

Never commit service-account JSON, private keys, tokens, production connection strings, or `.env` files. Use a secret manager in a real deployment.

## Local checks

```sh
npm install
npm run check
npm test
```

Apply `db/001_play_purchase_ownership.sql` to a dedicated PostgreSQL database before starting the service.

## Important deployment gates

This service is not production-ready until it has TLS termination, a managed secret store, a persistent PostgreSQL instance with backups, distributed rate limiting, monitoring/alerting, RTDN delivery and signature/authentication validation, token-chain ownership handling for replacements/upgrades, and real Google Play license-tester integration tests.

The service intentionally does not infer free-trial status from incomplete subscription data. Do not display a 30-day trial as active until the actual Play Console offer has been created and eligibility is verified.

No infrastructure is provisioned by this repository change. No billing plan is activated and no production secrets are required for unit tests.

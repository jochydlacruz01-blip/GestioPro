# PrimordiaSyn Play verification backend

This is an isolated Node.js service for the Demo branch. It is not deployed and does not enable subscriptions in the Android app.

## Implemented boundary

- Firebase Admin verifies the Firebase ID token, including revocation, and derives the owner from the verified UID.
- The request accepts only `purchaseToken`; package and product IDs are fixed server-side.
- Google Play Developer API `purchases.subscriptionsv2.get` is the source of purchase state.
- PostgreSQL stores a SHA-256 digest for ownership lookup and an AES-256-GCM encrypted token for authenticated RTDN reconciliation; raw tokens are never stored in plaintext.
- Repeated verification by the same UID updates the existing row; a different UID cannot take ownership.
- Unknown and pending states fail closed. Read-only mode preserves business data access.
- A pending acknowledgement is sent to Google only after the product and subscription state have been checked.

## Client IP and rate limiting\n\n- Subscription verification uses a shared PostgreSQL rate limiter: 60 requests per minute per client IP and 10 per minute per verified Firebase UID. If the limiter database is unavailable, verification fails closed with HTTP 503.\n- By default, Express does not trust `X-Forwarded-For`; the immediate socket peer is used as the IP identity. When deployed behind a reverse proxy, set `TRUST_PROXY_CIDRS` to a comma-separated list of the exact trusted proxy IPs/CIDR ranges. The proxy must overwrite or safely construct forwarded headers. Never use `*` or trust arbitrary client-supplied forwarded headers.\n\n## Health and readiness

- `GET /healthz` is a process liveness check and does not depend on external services.
- `GET /readyz` checks PostgreSQL connectivity and returns HTTP 503 when the ownership database is unavailable. It does not claim that Google Play or Firebase credentials have been validated.

## Required environment

- `DATABASE_URL`: PostgreSQL connection string with TLS enabled.
- `FIREBASE_PROJECT_ID`: Firebase project ID.
- `FIREBASE_SERVICE_ACCOUNT_JSON_B64`: optional base64-encoded Firebase Admin service-account JSON; otherwise use workload/application default credentials.
- `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON_B64`: base64-encoded service-account JSON with the minimum Google Play Developer API permissions.
- Legacy single-key mode: `PURCHASE_TOKEN_ENCRYPTION_KEY_B64` is the base64 encoding of a randomly generated 32-byte AES-256 key (version 1).
- Recommended versioned mode: `PURCHASE_TOKEN_ENCRYPTION_KEYS_JSON` is a secret JSON object mapping positive integer versions to base64-encoded 32-byte keys, and `PURCHASE_TOKEN_ENCRYPTION_ACTIVE_VERSION` selects the key used for new ciphertexts. Retain older keys until every row encrypted with that version has been re-encrypted and verified. Keep the key ring in a secret manager; never commit it.
- `PUBSUB_PUSH_AUDIENCE`: exact HTTPS audience configured on the Pub/Sub push subscription.
- `PUBSUB_PUSH_SERVICE_ACCOUNT_EMAIL`: dedicated service account email used by Pub/Sub for OIDC push authentication.
- `PORT`: optional HTTP port (default 8080).

Never commit service-account JSON, private keys, tokens, production connection strings, or `.env` files. Use a secret manager in a real deployment.

## Local checks

```sh
npm install
npm run check
npm test
```

Apply `db/001_play_purchase_ownership.sql`, `db/002_purchase_token_security.sql`, and `db/003_rtdn_event_ledger.sql` in order to a dedicated PostgreSQL database before starting the service. Existing rows without encrypted tokens require a fresh authenticated verification before RTDN can reconcile them.

## Real-time Developer Notifications (RTDN)

Configure a Pub/Sub push subscription to `POST /v1/google-play/rtdn` with OIDC authentication, the exact audience and dedicated service-account email configured above. Grant that service account permission to invoke the HTTPS endpoint. The handler verifies the OIDC token, validates the package/product, treats the notification only as a trigger, re-fetches the current subscription from Google Play, and updates only a purchase already claimed by a Firebase UID. Purchase tokens are AES-256-GCM encrypted at rest; their SHA-256 digests are used for lookup. Linked replacement tokens are bound to the original Firebase owner and protected by a unique predecessor index. Pub/Sub retries on transient 5xx failures. Unknown purchase tokens are acknowledged without granting access. Apply the encryption migration and configure the encryption key before enabling this push subscription.

## Important deployment gates

This service is not production-ready until it has TLS termination, a managed secret store, a persistent PostgreSQL instance with backups, distributed rate limiting, monitoring/alerting, real Google Play license-tester integration tests, and operational replay/dead-letter monitoring.

The service reports free-trial status only when Google Play's verified `offerPhase` for the supported product explicitly identifies `freeTrial` (or a proration phase whose original offer phase is `FREE_TRIAL`). Missing phase data remains unknown. Do not display a 30-day trial as active until the actual Play Console offer has been created and eligibility is verified.

No infrastructure is provisioned by this repository change. No billing plan is activated and no production secrets are required for unit tests.


### Expired or permanently unavailable purchase tokens

RTDN processing first confirms that the purchase token is already encrypted in the ownership ledger. If Google Play returns HTTP 410 for that owned token, the service marks the entitlement EXPIRED and disables renewal in the ledger. Google documents 410 for permanently invalid tokens and subscriptions that are no longer queryable after the retention window; neither condition can retain paid access. The event is acknowledged only after the durable ledger update succeeds. Other Google API errors remain retryable and do not mutate entitlement state.


### Voided subscription purchases and refunds

The RTDN handler also accepts `VoidedPurchaseNotification` events for subscription products only (`productType = 1`). It verifies ownership of the encrypted token and re-fetches the current subscription state from Google Play before changing entitlement. This is important because renewal orders can share a purchase token: a voided earlier order must not disable a later renewal that Google still reports as active. One-time product voids are rejected by this subscription-only service. The voided event is durably completed only after the current Play state is persisted; transient API or database failures are retried. The Google Play Voided Purchases API can be used as a separate reconciliation feed in a future operational worker, but is not currently polled by this service.


## Container image (build only; no deployment)

Build the production runtime image locally with Docker:

```sh
cd backend
docker build --pull -t primordiasyn-billing:local .
```

The image uses the official Node 24 Alpine runtime, installs production dependencies only, runs as the unprivileged `node` user, excludes local secrets and development files from the build context, and includes a liveness health check against `/healthz`. The SQL migrations are included for controlled, separately executed database administration; the container does not apply migrations automatically. Supply required credentials and database settings at runtime through a secret manager or protected environment injection. Do not bake secrets into image layers or commit an environment file. Building this image does not publish it, provision infrastructure, or incur a hosting charge.

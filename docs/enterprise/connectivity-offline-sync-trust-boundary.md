# Enterprise connectivity, offline synchronization and trust-boundary architecture

**Branch:** `enterprise-development`  
**Review date:** 2026-12-15  
**Inspected files:** Android manifest, app Gradle dependencies, settings/build configuration, `DeviceAuthenticationActivity.kt`, `GestionProDatabase.kt`, and the Enterprise DAO baseline.

## 1. Current implementation facts

The inspected Enterprise branch is still a local-first Android application, not an online multi-tenant system:

- The manifest declares no `android.permission.INTERNET` and no network security configuration.
- The app module has no declared HTTP client, Retrofit/OkHttp, WebSocket, WorkManager, or backend SDK dependency in its current dependency list.
- The Room database is schema version 28 and contains the existing local business entities. There are no tenant, branch, membership, sync cursor, outbox, inbox, or conflict tables in the current entity set.
- `DeviceAuthenticationActivity` invokes Android `BiometricPrompt` / device credential. This proves local device authentication only; it does not establish a cloud identity, tenant membership, role, or branch authorization.
- Google Play Billing is included, and its dependency comment says entitlement must be granted only after secure backend verification. The inspected repository has not yet established such a backend or verification client.
- Existing local database encryption/backup protections must remain intact, but encryption at rest does not establish tenant isolation or authorize access to server data.

These findings are a static source inspection. They do not claim that no infrastructure exists outside this repository; they establish that no production backend integration is currently represented in the inspected Android source/configuration.

## 2. Security boundary decision

Enterprise must distinguish four separate concepts:

1. **Device unlock:** biometric/device credential confirms a person can unlock this Android device. It is not an account identity.
2. **Account authentication:** a trusted identity provider proves the user controls an account and issues a short-lived authenticated session/token.
3. **Tenant membership and role:** the backend resolves whether that account is an active member of a specific company and what permissions it holds.
4. **Branch authorization:** the backend resolves the branches and operational scopes available to that membership for the requested action.

The Android client may cache a limited, signed offline authorization grant, but must never mint its own tenant membership or elevate its own role. A tenant or branch ID supplied by the UI is a requested scope, not proof of permission.

## 3. Recommended deployment topology

Use a versioned HTTPS API as the only trusted boundary between mobile clients and shared Enterprise data:

- **Android application:** UI, local encrypted cache, local operation queue, conflict presentation, device registration and token storage.
- **Identity provider:** account authentication, MFA/recovery policy, token issuance and revocation.
- **Enterprise API:** tenant membership, branch authorization, validation, idempotency, business commands, report scope and audit attribution.
- **Relational server database:** authoritative tenant/branch ownership, composite constraints, transactions and server-side uniqueness.
- **Object storage:** tenant-scoped private photos and backup artifacts, accessed only through short-lived authorized URLs or API mediation.
- **Sync coordinator:** durable outbox/inbox processing, cursor-based downloads, retries, deduplication and conflict outcomes.
- **Audit service/table:** append-only actor/action/scope/time/result records for sensitive operations.

The API must be the authority for all shared business mutations. Direct client-to-database access is prohibited. Do not choose a cloud vendor or identity provider until cost, region/data residency, operational ownership, recovery and service-level requirements are evaluated.

## 4. API contract principles

Every request that reads or mutates business data must be authenticated and evaluated against a server-derived context. A conceptual request envelope may include:

- request/operation UUID;
- API contract version;
- requested branch or company-wide scope;
- client/device identifier;
- client creation timestamp (informational, not authoritative);
- operation payload and canonical payload hash;
- optional expected aggregate version for optimistic concurrency.

The server derives actor, tenant, membership, role and permissions from the validated session and membership records. It validates the requested branch against that membership. The server must not trust client-supplied tenant ownership, actor identity, role, price/cost snapshots, stock balance, paid balance, or permission claims.

Responses should return a stable operation ID, authoritative aggregate version, server timestamp, outcome classification and any canonical values the client must reconcile. Avoid leaking whether foreign-tenant IDs exist.

## 5. Outbox/inbox and delivery semantics

Use **at-least-once delivery with idempotent processing**, not an assumption of exactly-once networking.

### Client outbox

Each locally queued command should persist:
- immutable operation UUID;
- tenant and branch scope captured from the active authorized context;
- aggregate type and local aggregate ID;
- command type and schema version;
- canonical payload and payload hash;
- creation time, attempt count, next retry time and state;
- optional dependency operation IDs.

Outbox state transitions should be explicit: Pending → Sending → Acknowledged, Rejected, or Conflict. A process crash must not lose a command or leave it permanently stuck in Sending. Retry with bounded exponential backoff and jitter; do not retry permanent validation/authorization failures indefinitely.

### Server idempotency

The server should enforce a unique idempotency key within an explicitly defined scope (tenant + operation namespace, with branch scope where appropriate). It stores the canonical payload hash and final result. Repeating the same key and same payload returns the original result; same key with different payload is a conflict. A key from another tenant must not reveal the original operation result.

### Server inbox and client download

Downloaded events/changes need a durable cursor and deduplication identity. Apply a page and advance its cursor atomically. If applying any event fails, do not advance beyond it. Clients must tolerate duplicate delivery and server-side event replay.

## 6. Conflict policy

Do not use a generic last-write-wins strategy for financial or stock records.

- **Sales, purchases, payments, reversals, returns, stock movements, production consumption and period closes:** immutable commands/ledger events with server-side validation; conflicts require rejection or an explicit compensating operation.
- **Inventory balances:** derive from an authoritative branch ledger/balance transaction; never merge two client balances by choosing the latest timestamp.
- **Catalog descriptions and non-financial preferences:** may use version-based optimistic concurrency and a documented resolution policy.
- **Customer/supplier profile edits:** compare aggregate version; present or record field-level conflict where safe, but never merge ownership IDs.
- **Period closing:** scope and snapshot are immutable once closed; corrections must use controlled adjustment/reopen policy with audit evidence.

Server time controls authoritative ordering and period policy. Client time is retained as metadata only.

## 7. Offline authorization model

Offline operation is a controlled capability, not an indefinite bypass:

- The backend issues a signed grant tied to user, tenant, membership version, allowed branch IDs, permission set, device key, issuance time, expiry and revocation epoch.
- The app validates the signature using a pinned/rotatable public key and enforces expiry locally.
- Grants should be short-lived and narrowly scoped. Sensitive actions (membership/role changes, user provisioning, company-wide exports, destructive restore, period close if policy requires online approval) should require online authorization.
- A queued command records the grant identifier used at creation. On reconnect, the server revalidates current membership and permission; expired/revoked grants do not guarantee acceptance.
- Define a maximum offline duration, clock rollback handling, device loss/revocation, token refresh and emergency account recovery before enabling production offline sync.
- A local biometric unlock may protect access to stored credentials but cannot extend or replace the signed grant.

## 8. Subscription entitlement boundary

The current Billing dependency is not proof of subscription entitlement. Enterprise subscription state must be verified server-side using Google Play purchase tokens and the appropriate Google Play Developer API integration. The backend stores token ownership, product/base plan, purchase state, acknowledgement/consumption status, expiry, grace/hold/cancellation state and account binding. The client must not unlock paid Enterprise features based solely on a local Billing callback or a locally editable preference.

Account-to-purchase binding, restore purchases, pending transactions, refunds/chargebacks, grace periods, account switching and duplicate token submission require explicit rules and tests.

## 9. Rollout phases and safety gates

1. **Contract and threat model:** approve identity provider, tenant/branch authority, API versioning, data residency, offline duration, conflict policy and subscription ownership.
2. **Server foundation:** implement identity/membership/branch authorization, tenant-aware schema, audit events, idempotency storage and integration tests before exposing business endpoints.
3. **Read-only pilot:** scoped catalog and reports, server authorization tests, pagination/cursor correctness, no financial writes.
4. **Command pilot:** a limited operation family with outbox/inbox, idempotent retries and reconciliation; expand only after negative isolation tests pass.
5. **Financial/stock commands:** payments, returns, transfers, production, period close and cancellation with ledger-based invariants and concurrency tests.
6. **Offline rollout:** signed grants, bounded offline command set, revocation/recovery drills and conflict monitoring.
7. **Entitlement and operations:** server-verified Play subscriptions, backup/restore scope, observability, incident response and disaster recovery.

No production sync should be enabled until cross-tenant and cross-branch negative tests, retry/replay tests, concurrent mutation tests, restore tests and security review pass.

## 10. Explicit non-changes

This document is an architecture decision proposal based on source inspection. It does not add internet permission, networking dependencies, a backend, authentication, sync workers, Room entities, schema migrations, billing verification, or changes to local Emprendedores behavior. No functional application code was changed.

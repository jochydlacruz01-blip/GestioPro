# Enterprise audit event, transactional outbox, and inbox contract

**Status:** normative architecture contract for implementation planning.  
**Scope:** PrimordiaSyn Enterprise only.  
**Baseline:** Room schema 28; this document does not create a migration or change runtime behavior.

## 1. Purpose and non-goals

Enterprise needs traceable records of sensitive business actions and reliable propagation of committed changes between devices and the server, including intermittent connectivity. This contract defines minimum guarantees for audit events, outbound queues, inbound deduplication, ordering, retry, offline authorization, and recovery.

It does not select a cloud provider, identity provider, message broker, or hosting topology. It does not claim synchronization, server authorization, or tamper-evident auditing currently exists in the Android application.

## 2. Trust boundaries

- The server is authoritative for identity, membership, tenant scope, branch scope, permissions, event acceptance, and audit ordering.
- Android may submit requested actions and locally generated operation identifiers; it cannot establish its own tenant, branch, role, permission, price, or stock balance.
- An offline grant is a bounded capability, not a substitute for current server authorization.
- Local queues and audit projections are not independently authoritative evidence against a compromised device.
- Every API request must derive tenant and membership from a verified identity session and validate requested branch access server-side.

## 3. Audit event contract

Each accepted event must carry at minimum:

| Field | Requirement |
|---|---|
| eventId | Globally unique immutable identifier. |
| tenantId | Server-derived tenant identifier. |
| branchId | Branch identifier for branch-scoped actions; otherwise explicit company scope. |
| actorUserId | Verified user identity; automated actions use a distinct system actor. |
| membershipId | Membership used for authorization. |
| deviceId | Registered device identifier, when applicable. |
| action | Stable, versioned action code, not display text. |
| resourceType / resourceId | Type and stable identifier of affected aggregate. |
| result | Accepted, rejected, reversed, or another controlled outcome. |
| occurredAt | Client-reported time retained as untrusted metadata. |
| receivedAt | Server timestamp assigned on receipt. |
| correlationId | Groups a user workflow across requests. |
| causationId | Identifies the command/event that caused this event. |
| aggregateVersion | Version of the aggregate after the accepted operation. |
| policyVersion | Authorization policy version used for the decision. |
| reasonCode | Controlled reason for overrides, denials, and reversals. |
| payloadSchemaVersion | Version of the event envelope. |
| payloadDigest | Digest of the canonical event payload. |

Use minimal structured changes or canonical hashes when full before/after snapshots are unnecessary. Do not copy full customer records, credentials, secrets, payment credentials, biometric material, or unnecessary personal data into the audit stream.

For financial and inventory actions, include references to immutable business ledger entries and operation identifiers. The audit event supplements; it does not replace the accounting or stock ledger.

### 3.1 Immutability and integrity

- Accepted events are append-only. Corrections are new events referencing the original; ordinary workflows cannot edit or delete history.
- Enforce uniqueness for eventId and server-side operation/idempotency key.
- Store server receipt time and authorization metadata separately from client-reported time.
- Server-managed hash chains or signed checkpoints may provide tamper evidence. A hash chain alone does not prove a compromised server or privileged operator did not rewrite history; anchor periodic signed checkpoints in a separately controlled location.
- Restrict audit read/export permissions, record audit access, and apply a documented retention policy.
- Define legal retention, deletion, and privacy obligations before production. Immutability must not justify indefinite retention of unnecessary personal data.

## 4. Transactional outbox

A domain mutation that must synchronize and its outbox event must commit atomically in the same database transaction.

Required outbox attributes:
- eventId, tenantId, branchId, aggregateType, aggregateId;
- aggregateVersion and per-aggregate sequence;
- eventType and payloadSchemaVersion;
- canonical payload and payloadDigest;
- idempotencyKey / operationId;
- createdAt, nextAttemptAt, attemptCount;
- delivery state, lease owner, lease expiry, and last error category.

### 4.1 Write protocol

1. Obtain a verified local session and applicable offline grant.
2. Validate local invariants and authorized tenant/branch scope.
3. Execute the domain ledger mutation.
4. Allocate aggregate version/sequence under concurrency control.
5. Insert the outbox record with stable eventId and idempotency key.
6. Commit domain mutation and outbox record together.
7. Only after commit, allow a worker to attempt delivery.

If the domain transaction rolls back, no outbox event may remain. If the process stops after commit, the durable outbox record remains eligible for delivery.

### 4.2 Delivery and retry

- Delivery is at-least-once. Exactly-once network delivery is not assumed.
- The server deduplicates by tenant + producer identity + idempotency key and verifies that a repeated key has the same payload digest.
- Reuse of a key with a different payload is a hard conflict, never a silent overwrite.
- Claim records using bounded leases so workers do not normally deliver the same item concurrently. Lease expiry recovers work after process death.
- Retry transient transport, timeout, and server-unavailable failures with exponential backoff and jitter, bounded by a maximum delay.
- Do not automatically retry permanent validation, authorization, schema, or ownership failures without changing the request.
- Preserve last error category and diagnostic correlation ID; never log secrets or raw sensitive payloads.
- After a defined retry/age threshold, move the item to a blocked/dead-letter state requiring reconciliation. Never silently discard it.
- A successful acknowledgement identifies the accepted event and server receipt/version. Only then mark the local item delivered.

## 5. Inbox and server deduplication

Each consumer maintains a durable inbox/deduplication record with a unique key such as (consumerId, producerId, eventId).

The consumer must:
1. Authenticate the producer and validate tenant membership and branch scope.
2. Validate envelope and payload schema versions.
3. Verify payload digest and idempotency contract.
4. Check aggregate version/sequence and causation references.
5. Apply the event and persist the inbox receipt atomically.
6. Return the original acknowledgement for a valid duplicate without applying the business effect twice.

A duplicate eventId with a different digest is a security/integrity incident. A gap in aggregate sequence is not permission to skip events: defer, request missing events, or enter explicit reconciliation.

## 6. Ordering, concurrency, and conflicts

- Preserve strict ordering per aggregate where operations are non-commutative.
- Do not require a single global order across unrelated aggregates.
- Financial and inventory operations are ledger events; never resolve conflicting balances by last-write-wins.
- Reversals and corrections are compensating entries referencing the original operation, not destructive edits.
- Catalog/profile fields may use optimistic concurrency with aggregate versions and explicit conflict responses.
- The server rejects stale or unauthorized writes when policy requires current state.
- Transfers, payments, returns, stock adjustments, and period closing need domain-specific conflict rules before offline writes are enabled.
- A conflict remains visible and recoverable; the client must not report success until the authoritative outcome is known.

## 7. Offline authorization grant

An offline grant must be signed by the server and bound to:
- tenantId and membershipId;
- userId and registered deviceId;
- explicit allowed branch IDs and permission codes;
- permitted operation classes and monetary/quantity limits;
- issuedAt, notBefore, expiresAt, and policyVersion;
- unique grantId and revocation epoch/version.

The client verifies signature and device binding before accepting an offline operation. The server revalidates grant, expiry, revocation state, membership, operation class, and scope on upload.

High-risk actions require online authorization or an explicit policy-approved approval flow. Expired grants cannot be extended by changing the device clock. Offline acceptance is provisional until server acknowledgement.

## 8. Operational observability and recovery

Monitor:
- pending outbox count and oldest pending age;
- delivery success/failure rates by error category;
- expired leases and repeated attempts;
- dead-letter count and age;
- inbox duplicate rate and digest conflicts;
- aggregate sequence gaps;
- server acknowledgement latency;
- revoked/expired offline grant submissions;
- audit event ingestion delay.

Provide authorized reconciliation tools to inspect an event envelope, retry transient failures, request missing sequence ranges, or resolve a domain conflict through a compensating business action. Manual repair must itself create an audit event.

Recovery must survive process death, device restart, network changes, and repeated upload. Backups must preserve pending outbox records or explicitly document and validate an export/recovery strategy. Restoring a backup must not replay accepted financial effects because server deduplication is authoritative.

## 9. Security and privacy controls

- TLS is mandatory; server authentication and token validation are mandatory.
- Encrypt sensitive local data at rest using the approved key-management design.
- Never place access tokens, passwords, secrets, payment credentials, or biometric data in event payloads or logs.
- Apply least privilege to audit readers, export operators, support staff, and background workers.
- Rate-limit and size-limit event ingestion; reject malformed or oversized envelopes.
- Validate tenant and branch ownership from server records, not payload claims.
- Treat device time, client role claims, client stock balances, and client-provided aggregate versions as untrusted.
- Record authorization denials and administrative changes without exposing unnecessary personal data.

## 10. Required implementation and verification gates

Before implementation:
- Approve event taxonomy and retention schedule.
- Select identity/session and backend architecture.
- Decide supported offline operation classes and grant expiry/revocation SLA.
- Define aggregate versioning and ordering for every financial/inventory aggregate.
- Define outbox storage, encryption, cleanup, and backup behavior.
- Specify server idempotency retention and reconciliation ownership.

Required automated tests:
- Domain mutation and outbox insertion commit/rollback atomically.
- Process death after commit does not lose the event.
- Repeated upload applies a financial/inventory effect once.
- Same idempotency key with different digest is rejected.
- Lease expiry permits recovery without concurrent double application.
- Out-of-order aggregate events are deferred or reconciled.
- Cross-tenant and cross-branch submissions are rejected.
- Expired, revoked, wrong-device, and wrong-permission grants are rejected.
- Server acknowledgement and local delivered state recover safely after interruption.
- Audit corrections are append-only and access to audit exports is itself audited.
- Backup/restore preserves pending work without duplicate server effects.

## 11. Current implementation status

This is a design contract only. It does not add tables, Room entities, migrations, workers, API endpoints, server services, signing keys, or runtime authorization. The existing Room v28 application must not be described as having a transactional outbox, inbox, offline grant enforcement, server audit ledger, or functional multi-tenant synchronization until those components are implemented and tested.

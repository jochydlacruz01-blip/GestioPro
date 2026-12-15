# Enterprise backend API and trust-boundary contract

- Branch: `enterprise-development`
- Design baseline: `be62318be1b620bf40f36880d2fc8557d2f87044`
- Status: proposed contract; no backend service or endpoint implementation exists in this repository baseline.
- Compatibility: this contract is Enterprise-only and must not be imported into the Emprendedores release line.

## 1. Architecture decision

PrimordiaSyn Enterprise requires an authoritative server for identity, tenant membership, branch authorization, subscription entitlement, idempotency, cross-device synchronization and audit history. The Android application is an untrusted client. A tenant ID, branch ID, role, permission, device timestamp, cached profile, local database row or client-generated "authenticated" context is only a request selector/claim; none proves authorization.

The server must derive the effective tenant and actor from a validated session, verify active membership, resolve requested branch scope, evaluate permission, and enforce the same scope in the database transaction. Local Room data supports offline work and user experience but is not the authority for cross-tenant security or final financial/inventory conflict resolution.

**No backend provider or hosting platform is selected by this document.** Do not add Firebase, a custom server, or a third-party identity vendor by assumption. Select the backend and identity provider only after deployment, data residency, operational ownership, cost, recovery and security requirements are reviewed.

## 2. Trust boundaries

1. **Android UI:** untrusted input. Hiding controls is usability, not authorization.
2. **Android local database:** encrypted at rest where supported; device-local cache/queue. Treat a rooted/compromised device as hostile.
3. **Transport:** TLS required; reject cleartext and invalid certificates. Use short-lived access tokens and rotating refresh credentials; never embed server secrets in the APK.
4. **API gateway/service:** authenticate token, resolve actor, tenant membership, branch assignments, entitlement and permissions on every request.
5. **Domain transaction:** validate business invariants and ownership again; apply idempotency and optimistic concurrency.
6. **Server database:** composite tenant ownership keys and relational constraints prevent cross-tenant/cross-branch references.
7. **Audit and event delivery:** append immutable audit/outbox records in the same transaction as the business mutation.
8. **Operations:** secret management, key rotation, backups, restore drills, rate limits, monitoring, incident response and retention are server responsibilities.

## 3. API conventions

- Version prefix: `/v1`; breaking changes require a new major version.
- JSON UTF-8; timestamps RFC 3339 UTC; money integer minor units plus ISO 4217 currency code; quantities integer milli-units (or an explicitly versioned precision).
- IDs are opaque UUIDs/ULIDs; clients must not assume sequential IDs or global ordering.
- Every mutation carries `Idempotency-Key` and `If-Match`/aggregate version where concurrency applies.
- Every response includes `requestId`, `serverTime`, and stable machine-readable error `code`.
- Pagination uses opaque cursors bound to actor, tenant, branch scope, filter and snapshot. A cursor cannot be replayed under a different context.
- No API accepts client-supplied `actorId`, role or permission as authoritative identity.
- Tenant/branch selectors are validated against authenticated membership. Server-side context is never copied blindly from a payload.

## 4. Proposed resource surface

| Resource | Read scope | Mutation rules |
|---|---|---|
| `/session` | Current actor and session | Refresh/revoke; never return secrets |
| `/me/tenants` | Tenants with active membership | Tenant selection validates membership |
| `/tenants/{tenantId}/members` | Owner/admin permissions | Invite, suspend, revoke, role assignment with audit |
| `/tenants/{tenantId}/branches` | Tenant membership; branch list filtered by permission | Create/archive branch with explicit permission |
| `/tenants/{tenantId}/catalog/products` | Tenant-wide or branch policy | Versioned product changes; uniqueness scoped to tenant |
| `/tenants/{tenantId}/branches/{branchId}/inventory` | Authorized branch | All quantity changes are ledger commands |
| `.../sales`, `.../purchases` | Authorized branch | Atomic aggregate + lines + payment + stock + audit/outbox |
| `.../transfers` | Authorized source and destination branches in same tenant | Approval, dispatch, receipt and discrepancy state machine |
| `.../reports` | Explicit report permission and scope | Export request is independently authorized |
| `/sync/push` | Validated session and grant | Accept bounded ordered event batch; per-event result |
| `/sync/pull` | Validated session and branch grants | Cursor-bound changes; no cross-scope payloads |
| `/audit-events` | Explicit audit permission | Read-only; append only through domain transaction |
| `/backups` | Owner/admin plus backup permission | Tenant/branch scoped export and controlled restore workflow |

The route table is logical, not a promise that each resource must be a separate HTTP endpoint. Prefer a small, versioned command/query surface over exposing DAO-shaped CRUD endpoints.

## 5. Error contract

| HTTP status | Stable code examples | Client behavior |
|---|---|---|
| 400 | `INVALID_COMMAND`, `INVALID_CURSOR` | Correct request; do not retry unchanged |
| 401 | `SESSION_EXPIRED`, `TOKEN_INVALID` | Refresh once or require sign-in |
| 403 | `MEMBERSHIP_REQUIRED`, `BRANCH_ACCESS_DENIED`, `PERMISSION_DENIED`, `ENTITLEMENT_REQUIRED` | Mark command rejected; do not retry automatically |
| 404 | `RESOURCE_NOT_FOUND` | Avoid disclosing whether foreign-scope resource exists |
| 409 | `VERSION_CONFLICT`, `IDEMPOTENCY_PAYLOAD_MISMATCH`, `BUSINESS_INVARIANT_CONFLICT` | Reconcile explicitly; never last-write-wins for money/stock |
| 422 | `VALIDATION_FAILED`, `INSUFFICIENT_STOCK` | Show actionable domain error |
| 429 | `RATE_LIMITED` | Retry according to server `Retry-After` |
| 5xx | `TEMPORARY_SERVER_FAILURE` | Bounded retry with same idempotency key |

Error messages shown to users must not leak foreign tenant names, IDs, existence or membership details.

## 6. Sync command envelope

Each queued command has immutable identity and intent:

```json
{
  "eventId": "opaque-id",
  "idempotencyKey": "opaque-key",
  "tenantSelector": "opaque-tenant-id",
  "branchSelector": "opaque-branch-id",
  "aggregateType": "Sale",
  "aggregateId": "opaque-aggregate-id",
  "aggregateVersion": 7,
  "commandType": "Sale.Create",
  "schemaVersion": 1,
  "occurredAt": "2026-12-15T00:00:00Z",
  "payloadDigest": "sha256:...",
  "payload": {}
}
```

The envelope is a transport format, not proof of authority. Server ignores any client actor/role claims, authenticates the request, verifies tenant and branch membership, validates the payload digest, checks idempotency key + payload digest, enforces aggregate version, then applies domain logic.

- Same key + same digest: return original durable result.
- Same key + different digest: reject with conflict and emit a security/integrity signal.
- Duplicate event ID: return original result only if digest and command identity match.
- Out-of-order dependent event: defer/reject with a retryable dependency result; never apply an invalid partial aggregate.
- Financial and stock events: no last-write-wins.
- Accepted response must be durable before acknowledgement is returned.

## 7. Offline authorization policy

Offline operation is a bounded capability, not a second authority.

A signed offline grant should bind: actor, tenant, membership version, permitted branch IDs, permission set, device public-key identity, issue/expiry time, maximum offline duration, grant ID and server signature/key ID. The client verifies signature and local expiry, but server revalidates current membership and permissions when commands reconnect.

- Grant cannot be extended by changing device wall clock.
- Revoked/suspended membership blocks server acceptance on reconnect.
- Protected commands outside grant scope are denied locally and again by server.
- High-risk operations (membership/role changes, subscription/billing, tenant deletion, cross-branch transfer approval, restore, sensitive exports) require online authorization.
- Offline writes must be clearly marked pending, never represented as server-confirmed.
- Offline inventory/cash decisions require an explicit product policy for reservation/oversell and conflict resolution; do not silently accept negative stock or overwrite server balances.

## 8. Transactional server processing

For each accepted command, in one server database transaction:

1. Resolve authenticated actor and active membership.
2. Authorize tenant, branch and permission.
3. Check idempotency key and payload digest.
4. Validate aggregate version and business invariants.
5. Apply all domain records and append-only ledger entries.
6. Append immutable audit event.
7. Insert outbox event(s).
8. Persist idempotency result and response.
9. Commit, then acknowledge.

If any step fails, no business mutation, audit event, outbox event or idempotency success result may be partially committed.

## 9. Unresolved decisions before implementation

- Backend hosting/provider and accountable operator.
- Identity provider, MFA, account recovery and invitation model.
- Server database and tenant isolation mechanism (shared database with mandatory tenant keys vs database/schema per tenant).
- Subscription entitlement source and grace/offline policy.
- Data residency, retention, deletion/export and privacy obligations.
- Offline grant maximum duration and high-risk command policy.
- Stock reservation, negative-stock policy, transfer approval and costing method.
- Currency policy for tenants with branches in different countries.
- Backup encryption/key custody and restore/import policy.
- Observability, incident response, recovery objectives and support access model.

## 10. Implementation gates

Do not implement client-side authentication claims as a substitute for server authorization. Do not add network calls until the backend contract and provider are selected. Before production data is enabled, require threat model review, API authorization tests, relational isolation tests, idempotency/replay tests, concurrency tests, migration/restore drills, security review and operational runbooks.

## 11. Current baseline

The Android application baseline inspected for this branch has Room schema 28 and no identified Enterprise API/backend module, identity service, sync worker, or server-side authorization boundary. Existing local database encryption/backup controls do not create multi-tenant isolation. This contract is a prerequisite design artifact, not a claim that cloud sync or Enterprise security has been implemented.

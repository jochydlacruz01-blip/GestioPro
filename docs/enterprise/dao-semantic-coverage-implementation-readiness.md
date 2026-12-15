# Enterprise DAO semantic coverage and implementation readiness

**Branch:** `enterprise-development`  
**Baseline reviewed:** `a462cf7f86172dfbd8a8c6bb884035bf4d23ca43`  
**Status:** architecture and static-audit consolidation; no runtime isolation implementation.

## 1. Purpose

This document consolidates the DAO, transaction, entity, migration, reporting, backup, and authorization findings into an implementation sequence. It is intended to prevent a partial tenant/branch retrofit from being mistaken for Enterprise isolation.

The current Room v28 model remains a single-business local database. Existing transaction atomicity and validation are useful foundations, but they do not establish tenant ownership, branch authorization, or cross-tenant integrity.

## 2. Evidence coverage

The current static evidence set covers:

- 23 Room entities and their declared indexes/foreign keys.
- 143 DAO query annotations, inventoried by referenced tables and mapped to intended scope.
- 31 declared `@Transaction` annotations; an initial extraction captured 30 method bodies, so the annotation/body inventory must be reconciled before claiming complete method-level coverage.
- Detailed transaction semantics for sales, purchases, production, stock adjustments, returns, payments, expenses, opening balances, and period closing.
- Reporting, dashboard, aging, inventory movement, bank statement, and CSV export call paths.
- Room migration registration through schema 28 and the backup/restore path.
- Existing device authentication, network declarations, dependencies, and local profile storage.

This evidence is source-level/static. It does not prove runtime behavior, inspect every caller branch, or establish that no external backend exists outside this repository.

## 3. Coverage matrix and priority

| Domain | Existing behavior worth preserving | Enterprise blocker | Priority |
|---|---|---|---|
| Catalog/products | Product validation, SKU and barcode handling, cost/quantity precision | Product ownership is implicit; global SKU/barcode uniqueness; stock and cost embedded in product | P0 |
| Customers/suppliers | Opening-balance ledgers and payment/reversal safeguards | No tenant ownership; opening debt visibility/scope unresolved | P0 |
| Sales and sale lines | Atomic sale/line/stock writes, conditional stock decrement, snapshots | No authenticated tenant/branch context; parent-child integrity not tenant-aware | P0 |
| Purchases and purchase lines | Atomic purchase/line/stock/cost updates | No authenticated tenant/branch context; supplier/product scope not enforced | P0 |
| Payments and reversals | Idempotency references and compensating entries | Idempotency namespace and ownership not tenant-scoped; caller must retain stable keys | P0 |
| Returns | Parent-line checks, cumulative caps, stock/refund safeguards | Scope is validated by IDs/app logic, not tenant/branch-aware relational constraints | P0 |
| Inventory and production | Stock movement ledger, operation IDs, grouped consumption, atomic production | Single global stock/cost balance; no branch balance ledger | P0 |
| Expenses and cash | Atomic writes, opening balances, void/reversal safeguards | No branch/tenant scope; void retry and adjustment semantics need hardening | P0 |
| Banking and period close | Transfer-aware reporting and transactional close | Bank account identity/ownership unresolved; month uniqueness and close aggregates global | P0 |
| Reports and dashboard | Bounded detail paging, stable ordering, return/cancel-aware totals | Queries are unscoped; aging historical semantics inconsistent; dashboard lacks branch/company scope | P0 |
| Exports | Existing PDF/CSV outputs and paged detail export | No immutable authorized scope or snapshot; summary/detail consistency risk | P0 |
| Backup/restore | Encrypted backup, integrity checks, staging and rollback | No tenant/scope manifest; legacy profile/data assignment requires explicit ownership confirmation | P0 |
| Identity and sync | Device unlock exists | No account identity, membership, server authorization, outbox/inbox, or sync runtime in reviewed app source | P0 |

P0 means the capability cannot safely be exposed as a multi-tenant Enterprise feature until addressed. It does not mean the existing single-business application is unusable.

## 4. Required contracts before schema implementation

### 4.1 Authenticated scope

Every read/write use case must receive an immutable context produced by a trusted identity/authorization boundary:

- tenant ID and authenticated actor/membership;
- authorized branch ID for branch operations, or an explicit company-wide scope;
- permission and policy version;
- device/session context where applicable.

A caller-supplied tenant or branch string is not proof of authorization. The backend must independently validate membership, scope, permission, and current policy.

### 4.2 Relational ownership

The schema must make cross-tenant references impossible at the database level where practical:

- tenant-owned records need tenant-qualified candidate keys;
- branch-owned records need tenant+branch-qualified candidate keys;
- child rows must reference parent rows through ownership-aware composite foreign keys;
- unique business identifiers must be scoped according to an approved policy;
- nullable parent references must still be checked against the same tenant/scope.

Application checks remain necessary but are not a substitute for relational constraints.

### 4.3 Branch inventory

Do not retrofit branch ID onto the current global product quantity and assume inventory isolation is solved.

Separate:
- tenant-owned product catalog and product identity;
- branch-owned inventory balance keyed by tenant, branch, and product;
- append-only stock movement events;
- transfer aggregate and line ledger;
- valuation policy and reconciliation records.

Production, sale, purchase, adjustment, return, and transfer operations must update the correct branch balance and ledger atomically.

### 4.4 Idempotency and concurrency

All retriable financial/inventory operations need stable operation identity, tenant-scoped uniqueness, payload digest comparison, and deterministic replay behavior. A retry with the same key and same payload returns the original outcome; the same key with a different payload is rejected.

Concurrency tests must cover stock reservation/decrement, cumulative returns, payment reversals, duplicate production operations, transfer receipt, and period close.

### 4.5 Reporting and export

A report request must capture immutable:
- tenant and branch/company scope;
- actor and required permission;
- date range and timezone policy;
- currency and reporting policy version;
- consistent snapshot/cursor.

Historical aging must use event-effective balances as of the requested cutoff, not current denormalized invoice balances. CSV summary and detail data must share a consistent snapshot. Export permission must be checked separately from screen-read permission.

### 4.6 Legacy conversion and backups

Room 28 data must not be assigned silently to whichever tenant happens to be active. Migration requires explicit company/branch confirmation, preflight checks, ownership mapping, inventory reconciliation, a migration receipt, and a recoverable backup.

Historical migrations remain immutable. The 28→29 migration is blocked until the open policy decisions below are approved and fixtures exist.

## 5. Decisions still required

These decisions materially affect schema keys, migrations, and business semantics:

1. Whether customer and supplier opening balances are company-wide or branch-originated, and how branches see/pay them.
2. Whether bank accounts are company treasury accounts or branch-owned accounts; how cash drawers are identified.
3. Inventory valuation policy per branch, including transfer valuation, freight/landed cost, and negative-stock policy.
4. Scope and normalization rules for SKU, barcode, documents, external references, production operation IDs, and period close keys.
5. Whether delivery is pass-through income or part of gross margin, and how it appears in period profit.
6. Historical product name/SKU snapshot policy for reports.
7. Historical receivable aging event model and cutoff semantics.
8. Currency model: one base currency per tenant or multiple currencies with transaction-time FX snapshots.
9. Offline operation limits, revocation window, and approval rules for sensitive actions.
10. Identity provider, Enterprise API, database hosting, and backend ownership.

Do not silently select defaults for these policy decisions in a migration.

## 6. Implementation sequence

### Gate A — finish source audit
- Reconcile the 31 transaction annotations against extracted method bodies.
- Map every DAO query to its caller/use case and required scope.
- Inspect all write paths for stable operation keys and retry outcomes.
- Record any uncovered methods/callers as explicit gaps.
- Add tests only where they can validate current behavior without changing business semantics.

### Gate B — approve domain policies
- Resolve the decisions in section 5.
- Approve tenant/branch ownership for each entity and every nullable relationship.
- Approve branch inventory and transfer valuation semantics.
- Approve report cutoff and delivery accounting semantics.

### Gate C — schema and migration design
- Produce final schema 29 entity/key/FK/index design.
- Prepare legacy Room 28 fixtures representing real edge cases and old backup formats.
- Prove deterministic ownership backfill and inventory reconciliation on copies.
- Define rollback and interrupted-migration recovery.
- Only then implement a forward-only 28→29 migration.

### Gate D — local authorization and persistence
- Introduce trusted scope types and repository/use-case boundaries.
- Scope every DAO query and write.
- Add composite ownership constraints and tenant-scoped uniqueness.
- Add negative cross-tenant/cross-branch tests.
- Add concurrency, idempotency, and rollback tests.

### Gate E — identity, backend, and synchronization
- Integrate identity and server-side membership/permission validation.
- Add transactional outbox/inbox, signed offline grants, idempotent sync, and conflict handling.
- Never trust client-supplied price, stock, tenant, branch, or permission as authoritative.

### Gate F — reports, exports, backup, and release readiness
- Enforce authorized scope on every report and export.
- Implement consistent snapshots and historical as-of semantics.
- Version backup manifests with tenant/scope/schema/assets metadata.
- Prove restore isolation, backup compatibility, reconciliation, and rollback.
- Run cross-tenant/branch security and end-to-end tests before Enterprise release.

## 7. CI status at this baseline

Workflow run `49460986460` for baseline `a462cf7f86172dfbd8a8c6bb884035bf4d23ca43`:

- Android build/static validation: **success** (unit tests, instrumented-test Kotlin compilation, lint, schema snapshot check).
- Instrumented emulator job: **failure** before tests executed. Android 16 emulator booted, but Gradle could not resolve the declared KSP plugin marker `com.google.devtools.ksp:com.google.devtools.ksp.gradle.plugin:2.0.21-1.0.28`. Three attempts failed with the same dependency-resolution error.
- Therefore the workflow is **not green**. This run does not establish an application test failure; instrumented tests did not start. Earlier successful instrumented runs exist, but do not replace validation of this exact commit.

The next CI investigation should distinguish repository/plugin-marker resolution from transient repository/network failure before changing dependency versions or build logic. Do not make a speculative KSP upgrade.

## 8. Explicit non-changes

This consolidation does not modify:
- Room schema or historical migrations;
- entities, DAO queries, transaction methods, or business calculations;
- authentication, network, backend, or synchronization runtime;
- UI, backup format, or production data.

No functional Enterprise isolation is claimed until Gates C–F are implemented and tested.

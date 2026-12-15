# PrimordiaSyn Enterprise — policy decision register

**Branch:** `enterprise-development`  
**Baseline commit:** `024d278fbced3ea97632f718ea7e0eb5b5903733`  
**Status:** open decision register; proposals are not approved business policy.  
**Scope:** Enterprise only. No production behavior or schema is changed by this register.

## How to use this register

- **OPEN** means the choice materially affects data ownership, accounting, security, migration, hosting or customer commitments and has not been approved.
- A **recommended direction** is a technical recommendation for review, not permission to hard-code it.
- Record the decision owner, approval date, rationale, affected schema/API versions and migration consequences before implementation.
- Never infer a choice from the current single-business Room database.
- Until a decision is approved, block irreversible migrations and user-facing promises that depend on it.

## Decision summary

| ID | Decision | Status | Recommended direction | Implementation gate |
|---|---|---|---|---|
| D-01 | Tenant database topology | OPEN | Shared relational database with mandatory tenant-qualified keys is a reasonable initial candidate; evaluate isolation and operational needs before selection. | Before backend schema |
| D-02 | Backend hosting/provider | OPEN | Select only after ownership, region, recovery, cost, security and operational support review. | Before network integration |
| D-03 | Identity provider and account lifecycle | OPEN | OIDC/OAuth-compatible provider with MFA and auditable recovery; server validates membership separately. | Before sign-in implementation |
| D-04 | Customer/supplier master data | OPEN | Tenant-wide master records with branch-origin attribution for operational activity. | Before schema 29 |
| D-05 | Opening balances | OPEN | Preserve tenant-level party ledger and explicit originating branch; define visibility/payment rights. | Before migration |
| D-06 | Bank and treasury scope | OPEN | Model treasury account ownership explicitly; do not assume every bank account belongs to a branch. | Before finance migration |
| D-07 | Inventory valuation | OPEN | Maintain branch-level ledger and snapshots; select valuation method with accounting review. | Before stock conversion |
| D-08 | Negative stock and reservation | OPEN | Default to blocking negative available stock unless an explicitly approved workflow allows controlled exceptions. | Before sales/purchase runtime |
| D-09 | Transfers and freight | OPEN | Track source dispatch, destination receipt, discrepancies and landed-cost treatment separately. | Before transfer release |
| D-10 | Offline authorization duration | OPEN | Short-lived, signed, device-bound grants; high-risk actions online only. Exact duration remains a product/security decision. | Before offline writes |
| D-11 | Conflict policy | OPEN | No last-write-wins for financial or inventory aggregates; explicit reconciliation/compensation. | Before sync runtime |
| D-12 | Audit retention and privacy | OPEN | Data minimization, restricted access, documented retention and legal deletion/export rules. | Before production audit |
| D-13 | Backup and restore scope | OPEN | Tenant-scoped authenticated manifest, explicit target confirmation and restore isolation. | Before Enterprise backup |
| D-14 | Currency model | OPEN | Define tenant base currency and whether branch transaction currencies/FX snapshots are supported. | Before multi-currency schema |
| D-15 | SKU/barcode/document uniqueness | OPEN | Tenant-scoped normalized identifiers; decide blank/null and normalization rules. | Before unique-index migration |
| D-16 | Delivery/extra-charge accounting | OPEN | Distinguish pass-through charges, revenue and cost; preserve transaction-time classification. | Before profit/report migration |
| D-17 | Historical aging semantics | OPEN | Event-based as-of cutoff with explicit timezone and due-date rules. | Before report release |
| D-18 | Subscription entitlement authority | OPEN | Server-verified entitlement; client billing state is not authorization. | Before license enforcement |
| D-19 | Data residency and deletion | OPEN | Establish jurisdiction, retention, export and deletion obligations for each market. | Before customer onboarding |
| D-20 | Recovery objectives and support access | OPEN | Define RPO/RTO, restore drills, break-glass controls and audited support access. | Before production operations |

## Decision records

### D-01 — Tenant database topology
**Question:** shared database with tenant-qualified keys, schema-per-tenant, or database-per-tenant?

**Recommendation:** compare a shared relational database with enforced composite tenant keys against isolated database-per-tenant operations. Shared database can simplify transactions, reporting and operations, but only if every table, relationship, query, cache key, job and backup path carries validated ownership. Database-per-tenant can strengthen blast-radius isolation but increases provisioning, migrations, connection management and cross-tenant operations.

**Required evidence:** threat model, expected tenant count/size, regulatory requirements, backup/restore design, cost model, tenant deletion process and cross-tenant test strategy.

**Do not:** choose shared DB merely because the current Android app uses one Room file.

### D-02/D-03 — Hosting and identity
Backend hosting and identity provider are coupled operational choices but should remain separately approved. Evaluate supported regions, encryption/key custody, audit logs, service availability, disaster recovery, vendor exit, MFA, invitation, recovery and account deletion. The API must authorize tenant membership and branch permissions independently of identity-provider claims.

### D-04/D-05 — Parties and opening balances
Customer/supplier master data can be shared across branches within one tenant while balances and activity remain attributable to their originating branch. The business must decide whether a branch can view/pay a debt originating elsewhere, whether centralized finance can settle it, and how consolidated statements avoid double counting.

### D-06 — Treasury
Decide whether bank accounts are company-wide treasury accounts, branch-owned accounts, or support both with an explicit `treasuryScope`. Cash drawers are normally branch/device-specific, but their ownership and handover rules must be explicit. Do not migrate legacy bank opening balances until the source profile confirms their real scope.

### D-07/D-08/D-09 — Inventory and transfers
The data model should separate product catalog, branch balance, append-only movements and transfer aggregate. Accounting must approve valuation method, rounding, transfer price/cost, freight allocation, damaged/lost stock, negative-stock exceptions, reservation timing and discrepancy resolution. No silent fallback to current global `ProductEntity.stockMilliUnits`.

### D-10/D-11 — Offline and conflicts
Security/product owners must approve grant lifetime, revocation exposure, device replacement, local data wipe, monetary limits and operations allowed offline. Financial and stock conflicts require domain-specific rejection or compensating entries. The client must show pending state until the server acknowledges acceptance.

### D-12/D-13 — Audit and backups
Define retention by event category, legal hold, personal-data minimization, tenant export/deletion, encrypted backup key custody, restore authorization, restore-to-new-tenant prohibition, and whether pending outbox records are preserved. A backup restore must not replay a financial operation already accepted by the server.

### D-14/D-15/D-16/D-17 — Financial semantics
Approve base and transaction currency, FX source/time/rounding, normalized identifier rules, delivery charge accounting classification and historical aging cutoff rules. These choices affect financial totals, unique indexes, historical comparability and migration reconciliation; they cannot be guessed by implementation.

### D-18/D-19/D-20 — Commercial and operational controls
Define server-side subscription entitlement verification, grace and suspension behavior, data residency/deletion obligations, support access, incident response, RPO/RTO and restore testing. Store listing or pricing decisions are outside this technical register.

## Approval template

For each decision, record:

- Decision ID and final choice.
- Decision owner and approver.
- Approval date and rationale.
- Alternatives considered and rejected.
- Affected entities, keys, APIs, permissions and reports.
- Migration/backfill and rollback impact.
- Security/privacy/accounting review evidence.
- Acceptance tests and release gate.
- Policy version/effective date.

## Current implementation gate

The repository baseline is a local single-business Room schema 28 application. The Enterprise design documents describe target ownership and contracts, but no backend, tenant membership service, server authorization, production sync runtime or branch inventory ledger has been established by this register. Keep schema 28 data and historical migrations unchanged until the relevant decisions, fixtures and forward-only migration tests are approved.

# Enterprise export and business-context audit

**Branch:** `enterprise-development`  
**Baseline reviewed:** `28f51ce672661e487234d3ee0541904819117ad0`  
**Scope:** static source audit; no runtime behavior or production code changed.

## 1. Current implementation

The application loads one global `BusinessProfile` from Android SharedPreferences under `nexora_business_profile`. The profile contains business identity/contact details, currency (DOP/USD), and the production-module flag. The profile is not keyed by a tenant or branch.

`MainActivity.kt` loads this profile once into Compose state and uses it across the application. It also stores UI preferences separately under `primordiasyn_ui`. The report/export flows are initiated from the same application-level screen.

The export implementation in `data/local/ReportExport.kt` provides:
- Monthly report CSV.
- Inventory movement CSV.
- Receivables aging CSV.
- Payables aging CSV.
- Paged transaction-detail CSV.
- Shared receipt text formatting and currency substitution.
- PDF text wrapping helpers used by the PDF report renderer.

The CSV builders accept report rows and, in several cases, a currency code. They do not accept a tenant or branch context. Therefore the builders themselves cannot enforce data ownership or branch scope; they rely entirely on the DAO queries and caller to supply already-scoped rows.

## 2. Export entry points observed

The report screen in `MainActivity.kt` exposes:
- Period report PDF and CSV.
- Inventory movements CSV.
- Accounts receivable auxiliary CSV.
- Accounts payable auxiliary CSV.

The period CSV flow re-reads transaction pages for the selected date range and formats them using the current global `BusinessCurrency.code`. The PDF flow similarly gathers report totals and detail rows before rendering. The auxiliary exports gather their row lists before calling the corresponding CSV builders.

**Finding:** the current export contract is application-global. There is no explicit `TenantContext`, `BranchContext`, export scope, or authenticated membership parameter at the export boundary. A future Enterprise implementation must not treat the current global profile or a UI-selected branch as authorization.

## 3. Risks and required controls

| ID | Risk | Priority | Required Enterprise control |
|---|---|---:|---|
| EXP-01 | Report/export queries have no explicit tenant scope | P0 | Require an authenticated tenant context at repository/DAO boundary |
| EXP-02 | Branch-level operational rows may be aggregated together | P0 | Require explicit branch scope or an authorized all-branches scope |
| EXP-03 | Global profile can be overwritten by restore | P0 | Store profile metadata per tenant; restore only after tenant/scope authorization |
| EXP-04 | Currency comes from a single global in-memory value | P1 | Resolve currency from the authorized tenant profile and include it in export snapshot |
| EXP-05 | Export files do not identify tenant/branch/scope or snapshot time | P1 | Add a versioned export manifest/header with scope and generated-at metadata |
| EXP-06 | Long-running/paged export could cross a context change | P1 | Bind one immutable export context and snapshot boundary for the whole export |
| EXP-07 | CSV formula injection | Mitigated in current builders | Preserve `csvTextCell` protections and add regression tests for every new text column |

## 4. Target Enterprise export contract

Every export request should be represented by an immutable request object conceptually containing:

- `tenantId`: mandatory.
- `scope`: either one authorized branch or explicitly authorized company-wide.
- `branchId`: mandatory for branch scope; absent only for company-wide scope.
- `requestedByUserId`: authenticated actor, not caller-supplied identity.
- `membershipId` / permission decision reference.
- `currencyCode`: resolved from the tenant/company settings, never trusted from an arbitrary client parameter.
- `dateRange`: validated inclusive range represented internally as a half-open interval.
- `generatedAt`: server-authoritative timestamp when a backend exists; local timestamp clearly marked while offline.
- `snapshotToken` or equivalent stable snapshot boundary for multi-page exports.

The data access layer must enforce the same tenant and branch scope for every page. The export renderer should receive only scoped, immutable rows and must not query the database directly.

## 5. Scope policy by export

| Export | Default Enterprise scope | Notes |
|---|---|---|
| Period financial report | Branch | Company-wide roll-up requires explicit permission and an explicit all-branches selection |
| Inventory movements | Branch | Must use branch-specific inventory balances and movement ledger |
| Accounts receivable | Branch or company-wide by permission | Customer identity may be shared at company level; receivable ledger remains tied to originating branch |
| Accounts payable | Branch or company-wide by permission | Corporate obligations need an explicit corporate scope, not an implicit null branch |
| Receipt / invoice | Originating transaction branch | Historical identity and currency must be preserved with the transaction snapshot |
| Backup | Explicit tenant-wide or branch-scoped mode | Never infer scope from currently selected UI branch |

## 6. Migration and compatibility requirements

- Keep Emprendedores' existing global profile and export behavior unchanged on its own branch.
- Enterprise must introduce tenant-owned settings without changing the legacy profile key in this branch until migration and rollback behavior are tested.
- A migrated legacy profile must be assigned to exactly one newly provisioned tenant through an explicit onboarding/migration operation.
- Existing historical documents must retain the currency and business identity that applied when they were created; do not silently reformat old transactions using a later tenant setting.
- Export filenames and metadata should identify scope without exposing sensitive personal information.
- Add tests for cross-tenant export denial, unauthorized branch denial, all-branches permission, context change during paging, CSV injection, and empty result sets.

## 7. Implementation sequence

1. Define immutable tenant and branch context types and permission contracts.
2. Move data access behind context-requiring repository interfaces.
3. Add scoped DAO methods and negative isolation tests before exposing exports.
4. Add a scoped export request and immutable export snapshot.
5. Update PDF/CSV renderers to accept the snapshot and resolved currency.
6. Add export manifest/versioning and audit events.
7. Validate backup/restore and legacy migration against the same tenant/scope model.

## 8. Audit limitation

This is a source-level audit of the current profile and export entry points. It does not claim that Enterprise isolation, authentication, backend authorization, scoped exports, or tenant-aware backup has been implemented. No database schema, DAO, export behavior, UI, or Emprendedores branch was modified.

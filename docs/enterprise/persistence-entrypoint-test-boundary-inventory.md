# Enterprise persistence entry-point and test-boundary inventory

**Branch:** `enterprise-development`  
**Baseline commit:** `fcf56007d50a2e05844a9b475d18d33c626315e3`  
**Review type:** static source and test inventory; no runtime behavior changed.

## Executive result

The production persistence boundary remains concentrated in `MainActivity.kt`, `GestionProDatabase.kt`, `GestionProDao.kt`, and the backup/restore coordinator. The review found no production repository, application-service, use-case, tenant-context, or branch-context layer between Compose and Room.

The principal finding from the prior DAO exposure and Compose inventories is therefore confirmed: the production UI obtains the database singleton, creates DAO references, performs persistence operations, and passes the raw DAO into multiple composables. This is a structural readiness gap for Enterprise isolation, not proof of a currently exploitable remote access path. No authenticated Enterprise tenant/branch scope is represented in these calls.

## Production source boundary

### Database lifecycle

- `MainActivity.kt` obtains the `GestionProDatabase` singleton and obtains `GestionProDao` directly.
- `GestionProDatabase.kt` exposes `gestionProDao()` from the Room database and owns singleton initialization/closure and migration registration.
- `DatabaseTransfer.kt` coordinates database close/reopen and backup migration/restore using the database singleton. This is a lifecycle/transfer entry point, not an application repository boundary.
- `GestionProDao.kt` is the direct Room DAO and contains the query and transaction methods inventoried in the prior DAO audits.

### Compose and application callers

The ten Compose functions that accept a raw `GestionProDao` remain:

1. `SaleReturnHistoryInline`
2. `PurchaseLineHistoryInline`
3. `PurchaseReturnHistoryInline`
4. `SaleReceivableHistoryCard`
5. `SupplierPayableHistoryCard`
6. `AccountStatementPanel`
7. `BarcodeScanButton`
8. `MultiItemTransactionEditor`
9. `StockAdjustmentEditor`
10. `OpeningBalancePaymentEditor`

In addition, `MainActivity.kt` itself creates DAO references and invokes DAO methods for customer/product/supplier maintenance, sales, purchases, returns, production batches, payment histories, cash and bank opening balances, period closing, expenses, and account opening-balance operations. This means removing DAO parameters from the ten child composables alone would not complete the boundary refactor; the parent screen's direct calls must also be routed through application-facing interfaces.

### Other production Kotlin files

- `ProductionModuleEditor.kt` does not directly reference `GestionProDao` or `GestionProDatabase` in the reviewed source. Its persistence integration should be traced through the callbacks/state supplied by its caller before refactoring.
- `ReportExport.kt` contains export/report construction, but it is not itself a tenant-aware repository or authorization boundary. Existing export scope risks remain as documented in the reporting/export audit.
- Domain math files (`AccountingMath`, `ForecastMath`, `Money`, `PaymentMath`, and `SaleMath`) are computation modules, not persistence boundaries.
- `DeviceAuthenticationActivity.kt` uses Android biometric/device-credential authentication. It does not establish an Enterprise user identity, tenant membership, branch assignment, or server-issued authorization context.
- `PlayBillingGateway.kt` is a Google Play Billing transport. It does not provide a server-side subscription entitlement verification boundary.

## Test boundary and coverage interpretation

The repository includes DAO and database instrumentation coverage, restore/recovery instrumentation, migration registry unit tests, and domain/math tests.

- `GestionProDaoInstrumentedTest.kt` directly creates a Room database and DAO and exercises persistence, migration, and database behavior.
- `RestoreRecoveryInstrumentedTest.kt` directly opens the database and DAO around restore/recovery scenarios.
- `MigrationRegistryTest.kt` verifies migration registry continuity and the current schema endpoint.
- `DatabaseInitializationPolicyTest.kt` covers database initialization policy.
- Domain and export tests cover selected calculations and output behavior.

These are useful single-database regression tests. They do **not** establish multi-tenant isolation, cross-tenant denial, branch authorization, membership revocation, tenant-scoped uniqueness, or server-side entitlement enforcement. Direct DAO use inside tests is expected and is not counted as a production UI leak.

## Enterprise risks and priorities

### P0 — before multi-tenant data can be enabled

1. Introduce an authenticated, immutable business/tenant and branch context supplied by a trusted authentication boundary; do not accept tenant identifiers from arbitrary Compose arguments.
2. Put DAO access behind repositories/application services whose operations require that context.
3. Replace raw DAO exposure in Compose with narrow query interfaces, immutable UI state, and intent callbacks.
4. Ensure every read, write, transaction, report, and export is scoped and authorized; a UI filter is not an isolation control.
5. Add negative isolation tests using at least two tenants and multiple branches, including attempts to read, mutate, export, restore, and reference another tenant's identifiers.

### P1 — before enabling Enterprise workflows

1. Trace callback ownership for `ProductionModuleEditor` and all report/export builders.
2. Define the boundary for backup/restore so an archive cannot silently overwrite or reassign another tenant's data.
3. Add integration tests for tenant and branch scope across sales, purchases, returns, stock, production, payments, expenses, and period closing.
4. Add server-backed identity, membership, role/permission, subscription entitlement, and revocation checks. Device biometrics remain a local unlock factor only.

## Safe implementation sequence

1. Freeze this source inventory as the pre-refactor baseline.
2. Introduce narrow interfaces and adapters that delegate to the existing DAO without changing query semantics or business calculations.
3. Add parity tests proving existing single-business behavior is unchanged.
4. Migrate one cohesive screen/use-case slice at a time, retaining the legacy path until parity is demonstrated.
5. Only after the tenant/branch schema and authorization decisions are approved, add scoped persistence and its migration tests.
6. Do not modify historical migrations; add forward-only schema changes after fixture and backfill contracts are approved.

## CI evidence

At review time, Enterprise validation run #20 for this baseline commit completed with conclusion **success**. The Android build/static job and Android 16 instrumented job both completed successfully. This is evidence for the current baseline only; every subsequent code change requires its own CI run.

## Explicit non-claims

- This inventory does not claim that Enterprise multi-tenancy is implemented.
- It does not claim that a backend, identity provider, or external infrastructure does not exist outside this repository; it records only what the reviewed Android source/configuration exposes.
- It does not authorize a Room schema migration, change backup formats, or alter business rules.
- No production Kotlin source, database schema, DAO query, migration, or runtime behavior was changed by this audit.

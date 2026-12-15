# Enterprise Room migration-chain audit

**Branch:** `enterprise-development`  
**Baseline reviewed:** `8484e85e875030efd75304b0506cf4a4dbcdb398`  
**Scope:** static review of `GestionProDatabase.kt`, the Room schema export directory, and the existing database initialization unit test. This is not a runtime migration certification.

## Executive result

- Room is currently at schema version **28** with 23 registered entities.
- The source registers a forward migration for every adjacent version from **1→2 through 27→28** (27 migration edges).
- The repository exports schema snapshots for **26, 27, and 28 only**. Historical JSON snapshots 1–25 are not present in this branch.
- The migration chain is shared by normal encrypted database startup and imported-backup migration through `registeredMigrations()`.
- No Enterprise migration has been implemented. The next schema change must be a new forward migration from 28, with a new exported schema snapshot and explicit legacy-data ownership strategy.

## Chain inventory

| Edge | Change summarized from source |
|---|---|
| 1→2 | Adds supplier, purchase, purchase-line, supplier-payment, stock-movement, sales-return, return-line, and period-closing structures and indexes. |
| 2→3 | Adds expenses and indexes. |
| 3→4 | Adds sales/purchases due dates and indexes. |
| 4→5 | Adds sale-line unit-cost snapshot. |
| 5→6 | Adds cost-snapshot reliability flags. |
| 6→7 | Adds active flags to customers and suppliers. |
| 7→8 | Adds expense and net-cash-flow period totals. |
| 8→9 | Adds refund totals and recalculates historical closing metrics. |
| 9→10 | Adds expense void metadata and recalculates closing metrics. |
| 10→11 | Adds product lead-time/safety-stock values and recalculates closing metrics. |
| 11→12 | Adds product description. |
| 12→13 | Adds optional product supplier reference and index. |
| 13→14 | Adds purchase returns and purchase-return lines. |
| 14→15 | Adds supplier-refund totals to period closings. |
| 15→16 | Adds stock movement cost snapshots, checking column presence to tolerate a known partially upgraded schema. |
| 16→17 | Adds payment method to customer and supplier payment records. |
| 17→18 | Adds payment method to sales and purchase returns. |
| 18→19 | Adds cash opening balances. |
| 19→20 | Adds production batches and consumption ledger. |
| 20→21 | Adds additional production cost. |
| 21→22 | Adds customer and supplier opening-balance fields. |
| 22→23 | Adds bank opening balances. |
| 23→24 | Adds customer and supplier opening-balance payment ledgers. |
| 24→25 | Adds reversal references and unique indexes to opening-balance payment ledgers. |
| 25→26 | Recreates the product supplier index omitted by some v25 entity definitions. |
| 26→27 | Adds optional sales delivery charge, guarded against an already-present legacy column. |
| 27→28 | Adds case-insensitive product barcode aliases and seeds them from existing nonblank product SKUs. |

## Positive controls observed

1. **One migration registry:** `registeredMigrations()` is passed to both the encrypted app database builder and `migrateBackupFile()`. This reduces the risk that restore and normal startup follow different migration paths.
2. **No destructive fallback observed:** the reviewed builder calls register migrations and do not call `fallbackToDestructiveMigration()`.
3. **Forward-only history:** the registered path advances one schema version at a time. Historical migrations should remain immutable.
4. **Some deployment-tolerance guards exist:** migrations 15→16 and 26→27 inspect existing columns before adding them.
5. **Barcode preservation intent:** 27→28 inserts existing nonblank product SKUs into the barcode alias table rather than discarding them.
6. **Initialization test exists:** `DatabaseInitializationPolicyTest` covers first install, interrupted initialization, and missing database after completed initialization. It does not test Room migration correctness.

## Risks and gaps requiring closure before Enterprise schema work

### P0 — Migration verification is not yet demonstrated

- There is no migration-specific instrumentation test in the reviewed test tree that constructs representative databases at historical versions and migrates them to the current schema.
- Only schema JSON snapshots 26–28 are tracked. The source chain covers 1–28, but this repository state cannot independently compare every historical migration result against its exact Room-exported schema.
- Static registration does not prove every SQL statement succeeds against real historical database layouts, including field variants.

**Required gate:** add migration tests for every available historical fixture, at minimum all versions with tracked schema snapshots and explicit fixtures for known field variants; assert Room schema validation, foreign-key integrity, preserved row values, and expected indexes after migration. Where older schema snapshots are unavailable, document fixture provenance and validate against known deployed layouts rather than inventing snapshots.

### P0 — Enterprise ownership backfill must be deterministic and reviewable

The existing schema has no tenant or branch ownership columns. A future migration cannot safely assign every legacy row to an arbitrary active tenant or branch. It must:
- create or obtain a confirmed legacy company and initial branch identity before data assignment;
- assign company-owned and branch-owned records according to the approved ownership matrix;
- preserve IDs, monetary snapshots, milli-unit quantities, timestamps, statuses, and reversal links;
- reconcile each product's current stock and cost into the initial branch inventory ledger;
- verify parent-child ownership consistency before enabling tenant-scoped access;
- stop and roll back if ownership or inventory reconciliation fails.

No silent assignment to whichever enterprise account happens to be signed in is acceptable.

### P1 — Migration edge cases that need explicit fixtures

- 15→16 tolerates either cost column already existing, but tests must cover neither, one, and both columns present.
- 26→27 tolerates an existing `deliveryCents` column; tests must verify both the normal and pre-existing-column paths and ensure historical totals remain unchanged.
- 27→28 uses `INSERT OR IGNORE` and a case-insensitive primary key. Tests must cover blank SKUs, whitespace trimming, duplicate/case-colliding values, and preservation of existing barcode mappings.
- 25→26 recreates an index with `IF NOT EXISTS`; verify the resulting index definition, not only its name.
- 8→11 recalculate historical period-closing values. Golden fixtures are needed to protect rounding, refunds, returns, cancelled sales, and reliability flags.
- 23→25 introduces payment and reversal ledgers. Verify external-reference uniqueness, nullable reversal uniqueness behavior, and preservation of payment history.

### P1 — Historical source and schema evidence

- Restore/import may encounter older database files whose version marker and physical columns differ. Current guards cover only two known column variants.
- Schema snapshots 1–25 are absent from the reviewed branch. Recovering them from trustworthy release artifacts or deployment fixtures is preferable to reconstructing them from assumptions.
- A backup migration test should use the same migration registry and verify that the imported database remains recoverable if validation fails.

## Enterprise migration contract

The first Enterprise schema release should not be implemented until the following are version-controlled on this branch:

1. Approved entity ownership and tenant/branch scope matrix.
2. A deterministic legacy tenant/initial-branch provisioning and backfill plan.
3. A normalized per-branch inventory opening-balance conversion with exact reconciliation.
4. Composite ownership relationship and index design, including tenant-scoped uniqueness.
5. Migration fixtures and negative cross-tenant/cross-branch tests.
6. Backup manifest/scope compatibility and rollback tests.
7. A forward migration from 28 and Room schema export generated from the actual compiler—not hand-authored JSON.

Historical migrations 1→28 must not be edited to retrofit Enterprise. The current Emprendedores data path must remain independently preserved.

## Test plan to add

| Test group | Minimum assertions |
|---|---|
| Chain registration | Every adjacent edge 1→2 … 27→28 is registered exactly once; no gap or duplicate edge. |
| Room validation | Migrated DB opens under Room without schema validation errors. |
| Integrity | `PRAGMA integrity_check`, `PRAGMA foreign_key_check`, expected indexes and columns. |
| Data preservation | IDs, relationships, monetary values, milli-units, dates, statuses, snapshots and reversal references unchanged unless a documented conversion applies. |
| Edge variants | Partial-column states for 15→16; existing delivery column for 26→27; barcode collision cases for 27→28. |
| Closing recalculation | Golden expected totals for sales, refunds, restock returns, costs, expenses and cancelled transactions. |
| Backup path | Same migration result through encrypted backup import; failure preserves the previous database and assets. |
| Enterprise backfill | All legacy rows resolve to one explicitly confirmed tenant and initial branch; no orphan or cross-tenant relation; stock totals reconcile exactly. |

## Current decision

**Do not add tenant/branch columns or alter Room version 28 yet.** First close the migration-test evidence gap and finalize ownership/backfill contracts. The current work is an audit and implementation-readiness artifact only; no application code, database schema, DAO, migration, backup format, or runtime behavior was changed.

# Enterprise migration plan from Room schema 28

**Branch:** `enterprise-development`  
**Baseline:** `dcc7087d808a24527f14c98d8b40635f10df59eb`  
**Status:** migration strategy and acceptance gates; no migration SQL or schema changes added.

## 1. Source baseline

The inspected Enterprise baseline declares Room schema version 28 and 23 application entities. The migration chain contains historical upgrades from earlier versions. Existing business data is stored in one local database and a single SharedPreferences business profile. Product stock and cost currently reside on the product row.

The migration must preserve all business ledgers, IDs, monetary values, quantity precision, relationships, profile settings, photos and backup compatibility. It must not infer a new company identity silently.

## 2. Migration principles

1. Never edit or delete historical migration steps already released.
2. Add a forward-only migration path from schema 28 to a new Enterprise schema.
3. Preserve original IDs and immutable financial snapshots.
4. Make migration atomic where SQLite permits; use a staged database and verified swap for operations that cannot safely fit one transaction.
5. Maintain a recoverable pre-migration backup and rollback path.
6. Never assign legacy data to a tenant without an explicit onboarding decision.
7. Do not migrate Emprendedores or change its branch as part of Enterprise development.
8. Do not claim migration safety until tests cover every supported starting schema and realistic data volume.

## 3. Proposed phases

### Phase A — preflight and identity provisioning
- Verify database integrity, schema version, required tables, foreign keys and profile validity.
- Create or select the Enterprise tenant and initial branch through explicit onboarding.
- Confirm the user is authorized to own/administer that tenant.
- Present the business identity and branch assignment to the operator for confirmation.
- Produce a tenant migration manifest with source database fingerprint and migration version.

If the database already has a tenant assignment, verify it; do not create a duplicate tenant.

### Phase B — tenant ownership backfill
- Add tenant ownership to tenant-scoped catalog and party records.
- Add tenant and branch ownership to operational records according to the approved scope matrix.
- Use the explicitly provisioned initial branch for legacy branch-level transactions.
- Ensure child rows inherit ownership from their parent and validate that the parent exists.
- Rebuild global unique indexes into tenant-scoped unique indexes only after duplicate analysis.
- Preserve IDs, references and timestamps.

### Phase C — branch inventory conversion
- Create one initial branch inventory balance per legacy product from the product's current stock and cost.
- Preserve existing stock movement history and associate it with the initial branch.
- Reconcile the migrated ledger-derived balance to the legacy product balance.
- Preserve legacy product catalog IDs and barcode aliases.
- Keep a migration reconciliation record for every product; stop on any unexplained difference.

### Phase D — profile conversion
- Convert the single legacy business profile into tenant-owned settings for the explicitly selected tenant.
- Preserve business name, owner/contact fields, tax ID, currency and production-module setting.
- Do not overwrite an existing tenant's profile if one already exists.
- Keep a reversible mapping from the legacy preference key to the new tenant profile during the compatibility window.
- Remove the global preference dependency only after all reads, writes, backup/restore paths and tests use tenant-owned settings.

### Phase E — backup and restore format
- Introduce a versioned manifest containing tenant ID, export scope, schema version, asset manifest, creation time and integrity metadata.
- Distinguish tenant-wide backup from branch-scoped export.
- Validate tenant identity and restore permission before replacing or importing data.
- Restore into staging, run SQLite integrity and foreign-key checks, reconcile tenant/branch ownership, then swap atomically.
- Legacy backups without tenant identity require an explicit import wizard and destination tenant confirmation.

### Phase F — activation
- Enable tenant-aware repositories and scoped queries only after the migrated database passes all checks.
- Record migration completion and source fingerprint.
- Run post-migration reconciliation and preserve a protected rollback artifact.
- If any gate fails, retain the original database and present a recoverable error; never open a partially migrated database as active.

## 4. Migration acceptance checklist

### Structural
- Room schema validation passes at the target version.
- Every table has the expected tenant/branch ownership.
- Composite foreign keys and indexes prevent cross-tenant references.
- Unique constraints are scoped according to the approved business policy.
- Foreign-key check returns zero violations.

### Data preservation
- Counts and stable IDs match for all source entities and child rows.
- Monetary totals match exactly in integer cents.
- Quantities match exactly in milli-units.
- All sale, purchase, payment, return, expense, production and closing references resolve.
- Product barcode aliases remain unique within the intended tenant scope.
- Profile values and currency are preserved.
- Photos and other external assets are present and checksum-verified.

### Inventory reconciliation
For each product in the initial branch:
- Migrated opening quantity equals legacy `stockMilliUnits`.
- Migrated opening valuation equals the legacy valuation under the documented conversion rule.
- Historical movements remain traceable.
- Opening + net movements reconciles to the migrated on-hand quantity.
- Any mismatch aborts activation.

### Security
- No row has a null or unresolved tenant.
- Every branch-level row references a branch in the same tenant.
- No child row references a parent from another tenant.
- A tenant A context cannot read tenant B fixtures.
- A branch A context cannot read branch B operational fixtures.
- Exports and backups cannot escape their authorized scope.

### Recovery
- Pre-migration backup can be verified and restored.
- Interrupted migration restarts safely or rolls back.
- Failed integrity check leaves the original database untouched.
- Re-running migration cannot duplicate tenant, branch, movement or opening-balance records.

## 5. Test matrix

Test from every supported Room schema version, not only 28:
- Empty database.
- Representative populated database with sales, partial payments, returns and supplier balances.
- Production batches and consumption.
- Products with fractional quantities and barcodes.
- Closed periods and opening balances.
- Large ledger volume and photos.
- Legacy encrypted backup and current backup.
- Corrupt file, wrong passphrase, missing asset, duplicate IDs and malformed profile.
- Process termination during staging, verification and activation.

Use golden fixtures with known counts, totals, quantities and checksums. Compare before/after manifests and reject unexplained differences.

## 6. Rollback and release controls

- Keep the original database file and assets untouched until activation succeeds.
- Write migrated output to a separate staging location.
- Verify staging integrity and application-level reconciliation before swapping.
- Preserve a migration journal with source/target versions and completion stage.
- Do not downgrade a migrated database by destructive reverse SQL; restore the protected pre-migration snapshot instead.
- Require explicit operator confirmation before irreversible tenant provisioning or legacy import.
- Release the migration behind an Enterprise-only feature gate until production-like test fixtures pass.

## 7. Outstanding implementation prerequisites

- Final tenant/branch schema and composite foreign-key strategy.
- Final inventory costing and transfer policy.
- Backend identity and authorization boundary.
- Tenant profile storage and backup manifest specification.
- Full per-query DAO scope inventory and test harness.
- Supported legacy schema versions and actual Room schema JSON artifacts.

This plan does not claim that a schema migration has been implemented or tested. No database, DAO, backup format, profile preference, or Emprendedores branch was changed.

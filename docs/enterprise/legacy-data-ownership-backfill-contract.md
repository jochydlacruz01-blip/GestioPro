# Enterprise legacy-data ownership and backfill contract

**Branch:** `enterprise-development`  
**Starting Room schema:** 28  
**Status:** proposed migration contract; no schema or application behavior changed.

## Objective

Define how a single-business Room 28 database becomes an Enterprise tenant with an initial branch without losing records, silently assigning data to the wrong company, or changing historical financial meaning.

The migration must be deterministic, transactional where SQLite permits, restart-safe, and auditable. It must not infer the target company from whichever account happens to be signed in.

## Required preflight identity

Before any legacy row receives ownership, the user or a trusted provisioning service must confirm:

- the Enterprise tenant/company ID and legal/business identity;
- the initial branch ID and branch identity;
- the migration source database identity and schema version;
- that this database belongs to the company being provisioned;
- the authorized actor and timestamp of the confirmation.

Persist a migration receipt with source fingerprint, target tenant/branch IDs, migration version, row counts, inventory reconciliation totals, and completion state. Do not store authentication tokens or passwords in the local database.

If the target identity is unavailable, ambiguous, or already bound to a different source database, abort before changing ownership.

## Proposed ownership mapping

| Existing Room entity/table | Enterprise scope after conversion | Backfill rule |
|---|---|---|
| CustomerEntity / customers | Tenant | Assign tenant ID. Preserve customer IDs and opening balances. |
| SupplierEntity / suppliers | Tenant | Assign tenant ID. Preserve supplier IDs and opening balances. |
| ProductEntity / products | Tenant catalog | Preserve product IDs and descriptive/pricing fields. Remove the assumption that its legacy stock fields remain authoritative after conversion. |
| ProductBarcodeEntity / product_barcodes | Tenant catalog | Derive tenant ownership through the referenced product; validate every barcode resolves to exactly one product in the tenant. |
| SaleEntity / sales | Branch | Assign the initial branch and tenant; validate optional customer belongs to the same tenant. |
| SaleLineEntity / sale_lines | Inherit from sale | Resolve parent sale; validate product belongs to the same tenant. Do not independently infer branch. |
| PaymentEntity / payments | Inherit from sale | Resolve parent sale; preserve payment method, external reference and timestamp. |
| PurchaseEntity / purchases | Branch | Assign initial branch and tenant; validate optional supplier belongs to same tenant. |
| PurchaseLineEntity / purchase_lines | Inherit from purchase | Resolve parent purchase; validate product belongs to same tenant. |
| SupplierPaymentEntity / supplier_payments | Inherit from purchase | Resolve parent purchase; preserve payment details. |
| CustomerOpeningBalancePaymentEntity | Tenant customer ledger, branch attribution required | Resolve customer; assign initial branch as the originating legacy branch, while retaining explicit tenant scope. |
| SupplierOpeningBalancePaymentEntity | Tenant supplier ledger, branch attribution required | Resolve supplier; assign initial branch as the originating legacy branch. |
| StockMovementEntity / stock_movements | Branch inventory ledger | Assign initial branch; validate product; reconcile movements to the converted opening balance. |
| SaleReturnEntity / sales_returns | Inherit from sale branch | Resolve sale and retain its branch/tenant. |
| SaleReturnLineEntity / sale_return_lines | Inherit from return | Resolve return and validate product and original sale-line relationships all belong to the same tenant and branch. |
| PurchaseReturnEntity / purchase_returns | Inherit from purchase branch | Resolve purchase and retain its branch/tenant. |
| PurchaseReturnLineEntity / purchase_return_lines | Inherit from return | Resolve return and validate purchase line and product ownership. |
| PeriodClosingEntity / period_closings | Branch | Assign initial branch; historical aggregates remain attributable to that branch. |
| ExpenseEntity / expenses | Branch | Assign initial branch; preserve void metadata and payment method. |
| CashOpeningBalanceEntity / cash_opening_balances | Branch | Assign initial branch; preserve dated opening entries. |
| BankOpeningBalanceEntity / bank_opening_balances | Explicit treasury scope; initially branch-attributed | Assign to initial branch only if the legacy profile confirms it represents that branch. Otherwise require an explicit corporate treasury decision and do not auto-convert. |
| ProductionBatchEntity / production_batches | Branch | Assign initial branch; validate produced product and preserve operation ID/cost snapshots. |
| ProductionConsumptionEntity / production_consumptions | Inherit from production batch | Resolve batch; validate consumed product belongs to tenant and stock movement branch. |

Opening-balance payment records are tenant-level customer/supplier financial history but require an origin branch for reporting and authorization. The final schema must represent both concepts explicitly; a single ambiguous scope column is insufficient.

## Inventory conversion — mandatory reconciliation

Legacy inventory is currently embedded in `ProductEntity.stockMilliUnits` and `costCents`. Enterprise inventory must be branch-owned. For a legacy single-location database:

1. Create exactly one initial branch inventory balance per product with nonzero or historically relevant stock/cost.
2. Carry forward the exact milli-unit quantity; do not round to whole units.
3. Preserve the legacy cost basis using an explicitly approved valuation interpretation. Do not silently reinterpret `costCents` as a new average-cost field if its existing semantics differ.
4. Create an auditable opening-balance event referencing the migration receipt.
5. Reconcile each product's legacy stock against the new branch balance exactly.
6. Reconcile the total quantity and valuation across all products.
7. Validate historical stock movements remain historical events and are not replayed a second time into current stock.
8. After successful reconciliation, make the branch inventory ledger authoritative; legacy product stock fields become compatibility data or are removed only in a later verified migration.

Abort if any product balance cannot be represented exactly, if duplicate opening events would be created, or if historical movements and current balance cannot be reconciled.

## Parent-child and cross-scope validation

Before adding/enabling composite ownership constraints, run a preflight scan that reports and blocks:

- sale line whose sale or product is missing;
- payment whose sale is missing;
- purchase line whose purchase or product is missing;
- supplier payment whose purchase is missing;
- return line whose return, source line, or product is inconsistent;
- production consumption whose batch or product is inconsistent;
- barcode whose product is missing or duplicated after tenant-scoped normalization;
- product supplier reference that does not resolve to a supplier in the same tenant;
- reversal reference that points to a missing payment, wrong ledger, or mismatched customer/supplier;
- duplicate values that violate the proposed tenant-scoped unique keys.

Existing SQLite foreign keys do not prove same-tenant ownership. These validations are required even when `PRAGMA foreign_key_check` returns no violations.

## Idempotency and restart behavior

- Migration receipt has a unique source-database fingerprint and target tenant/branch binding.
- Backfill operations use deterministic IDs or unique migration keys so a retry cannot duplicate opening balances or ledger events.
- A completed receipt cannot be applied to another tenant or branch.
- An incomplete migration must resume from a verified checkpoint or restore the pre-migration database; it must never mark itself complete with partial ownership.
- The pre-migration encrypted backup remains recoverable until post-migration validation passes.
- The migration must not delete legacy fields or source backup before all checks succeed.

## Required acceptance evidence

1. Row counts by entity before and after conversion.
2. Zero orphaned parent/child records.
3. Zero cross-tenant or cross-branch relationships.
4. Exact stock quantity reconciliation per product and branch.
5. Valuation reconciliation with approved rounding/precision rules.
6. Exact preservation of sale, purchase, payment, return, expense and closing totals.
7. No duplicate idempotency or opening-balance events after simulated retry.
8. Backup restore succeeds both before and after conversion.
9. Negative tests prove a second tenant cannot read or mutate any converted row.
10. A signed/authorized migration receipt identifies who confirmed the legacy company and branch.

## Decisions that must be explicit before implementation

- Whether customer/supplier opening-balance activity is visible company-wide or branch-filtered by origin branch.
- Whether bank opening balances are branch-owned or corporate treasury records.
- Exact legacy meaning of product `costCents` and how it seeds branch valuation.
- Whether customers and suppliers can be shared across branches with branch-specific relationship metadata.
- Tenant-scoped uniqueness policy for SKU, barcode, customer/supplier document, external references and production operation IDs.

## Release gate

Do not implement the 28→29 migration until the above decisions are approved in the Enterprise domain contract and automated fixtures exist. No historical migration 1→28 may be edited. The Emprendedores branch remains separate and untouched.

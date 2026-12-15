# Enterprise entity ownership, foreign-key and index audit

**Branch:** `enterprise-development`  
**Source:** `android/app/src/main/java/com/gestiopro/app/data/local/Entities.kt`  
**Source blob:** `c9cc38b3c5df1c53019b0c717ba8f6a5542cf8d4`

## Executive assessment

The current Room entities are designed for one local business. The inspected entity declarations do not establish tenant ownership or branch ownership. Foreign keys generally reference a single row ID, so SQLite can ensure that a parent exists but cannot prove that parent and child belong to the same tenant or branch. Existing uniqueness rules are likewise not automatically tenant-scoped.

## Entity inventory

| Table | Entity | Current ownership / scope | Current indexes | Current foreign-key targets |
|---|---|---|---|---|
| `customers` | `CustomerEntity` | No tenantId/branchId ownership contract detected in entity fields. | `value = ["document"], unique = true` | None |
| `products` | `ProductEntity` | No tenantId/branchId ownership contract detected in entity fields. | `value = ["sku"], unique = true`; `value = ["supplierId"]` | None |
| `sales` | `SaleEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"customerId"`; `"createdAt"`; `"status"`; `"dueAt"` | `CustomerEntity` ("customerId" → "id") |
| `sale_lines` | `SaleLineEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"saleId"`; `"productId"` | `SaleEntity` ("saleId" → "id"); `ProductEntity` ("productId" → "id") |
| `payments` | `PaymentEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"saleId"`; `"paidAt"`; `value = ["externalReference"], unique = true` | `SaleEntity` ("saleId" → "id") |
| `suppliers` | `SupplierEntity` | No tenantId/branchId ownership contract detected in entity fields. | `value = ["document"], unique = true` | None |
| `purchases` | `PurchaseEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"supplierId"`; `"createdAt"`; `"status"`; `"dueAt"` | `SupplierEntity` ("supplierId" → "id") |
| `purchase_lines` | `PurchaseLineEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"purchaseId"`; `"productId"` | `PurchaseEntity` ("purchaseId" → "id"); `ProductEntity` ("productId" → "id") |
| `supplier_payments` | `SupplierPaymentEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"purchaseId"`; `"paidAt"`; `value = ["externalReference"], unique = true` | `PurchaseEntity` ("purchaseId" → "id") |
| `customer_opening_balance_payments` | `CustomerOpeningBalancePaymentEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"customerId"`; `"paidAt"`; `value = ["externalReference"], unique = true`; `value = ["reversalOfPaymentId"], unique = true` | `CustomerEntity` ("customerId" → "id") |
| `supplier_opening_balance_payments` | `SupplierOpeningBalancePaymentEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"supplierId"`; `"paidAt"`; `value = ["externalReference"], unique = true`; `value = ["reversalOfPaymentId"], unique = true` | `SupplierEntity` ("supplierId" → "id") |
| `stock_movements` | `StockMovementEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"productId"`; `"createdAt"`; `"sourceId"` | `ProductEntity` ("productId" → "id") |
| `sales_returns` | `SaleReturnEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"saleId"`; `"createdAt"` | `SaleEntity` ("saleId" → "id") |
| `sale_return_lines` | `SaleReturnLineEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"returnId"`; `"productId"`; `"saleLineId"` | `SaleReturnEntity` ("returnId" → "id"); `ProductEntity` ("productId" → "id") |
| `purchase_returns` | `PurchaseReturnEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"purchaseId"`; `"createdAt"` | `PurchaseEntity` ("purchaseId" → "id") |
| `purchase_return_lines` | `PurchaseReturnLineEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"returnId"`; `"purchaseLineId"`; `"productId"` | `PurchaseReturnEntity` ("returnId" → "id"); `PurchaseLineEntity` ("purchaseLineId" → "id"); `ProductEntity` ("productId" → "id") |
| `period_closings` | `PeriodClosingEntity` | No tenantId/branchId ownership contract detected in entity fields. | `value = ["month"], unique = true` | None |
| `cash_opening_balances` | `CashOpeningBalanceEntity` | No tenantId/branchId ownership contract detected in entity fields. | `value = ["businessDate", "createdAt"]` | None |
| `bank_opening_balances` | `BankOpeningBalanceEntity` | No tenantId/branchId ownership contract detected in entity fields. | `value = ["businessDate", "createdAt"]` | None |
| `expenses` | `ExpenseEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"occurredAt"`; `"category"` | None |
| `production_batches` | `ProductionBatchEntity` | No tenantId/branchId ownership contract detected in entity fields. | `value = ["operationId"], unique = true`; `"productId"`; `"createdAt"` | `ProductEntity` ("productId" → "id") |
| `production_consumptions` | `ProductionConsumptionEntity` | No tenantId/branchId ownership contract detected in entity fields. | `"batchId"`; `"productId"` | `ProductionBatchEntity` ("batchId" → "id"); `ProductEntity` ("productId" → "id") |
| `product_barcodes` | `ProductBarcodeEntity` | No tenantId/branchId ownership contract detected in entity fields. | `value = ["productId"]` | `ProductEntity` ("productId" → "id") |

## Structural risks

1. **Cross-tenant references:** a child row can reference a parent ID without a composite tenant key proving ownership consistency.
2. **Global uniqueness:** SKU, documents, barcodes, external references, operation IDs, period keys, and other unique values must be reviewed individually and assigned tenant/branch scope according to business rules.
3. **Branch-owned operations:** sales, purchases, payments, returns, stock movements, expenses, production and cash closing records need branch context; children inherit and must be constrained to the parent's scope.
4. **Shared master data:** customers, suppliers, products and barcodes may be tenant-shared, but must never be shared across tenants by accident.
5. **Inventory model:** product-level stock/cost is incompatible with independent branch stock. Introduce a branch inventory balance plus append-only movement ledger, with transfer aggregates.
6. **Entity annotations alone are insufficient:** DAOs, transactions, unique constraints, migration backfill, backups and authorization must all enforce the same ownership contract.

## Recommended target constraints

- Every tenant-owned row receives non-null `tenantId`.
- Every branch-owned row receives non-null `branchId` and a composite relationship to its tenant/branch parent.
- Parent-child foreign keys should include tenant ownership, e.g. `(tenantId, parentId)` referencing a unique `(tenantId, id)` key; branch-scoped children should additionally prove branch consistency.
- Unique indexes must be explicit: tenant-wide identifiers use `(tenantId, normalizedValue)`; branch-local identifiers use `(tenantId, branchId, normalizedValue)`.
- Avoid a nullable tenant discriminator or a magic default tenant for legacy migration.
- Add negative tests attempting cross-tenant and cross-branch inserts, joins, updates, deletes, transfers and exports.

## Migration gate

Do not change the production schema until the ownership policy is approved in the Enterprise design, all foreign-key paths are mapped, legacy assignment is explicit, and migration tests prove data preservation and isolation. No functional application code was changed by this audit.

## Exact annotation verification (follow-up)

This section was checked against the complete 485-line source file, entity by entity, using each `@Entity` declaration's own annotation block. It supersedes any ambiguity from earlier automated extraction.

### Confirmed global uniqueness and primary-key behavior

- `customers.document` and `suppliers.document` each have a unique index within their own table. They are not one shared namespace. SQLite unique indexes permit multiple NULL values; this does not enforce tenant-scoped uniqueness.
- `products.sku` is globally unique in the current local database.
- `payments.externalReference` and `supplier_payments.externalReference` are separately unique per table; nullable values can repeat as NULL.
- `customer_opening_balance_payments.externalReference` and `supplier_opening_balance_payments.externalReference` are unique within their respective tables.
- `reversalOfPaymentId` is unique separately in each opening-balance payment table. This supports at most one row referring to a given non-NULL reversal target in that table; it does not itself prove that the target exists or that it belongs to the same customer/supplier.
- `production_batches.operationId` is unique in the current database.
- `period_closings.month` is unique in the current database.
- `product_barcodes.barcode` is the primary key and is declared with SQLite NOCASE collation, so barcode identity is globally unique case-insensitively in this database.
- Every entity's `id` primary key is a single-column key. There are no composite tenant/branch primary keys or unique ownership keys in the inspected declarations.

### Confirmed foreign-key coverage and notable omissions

The declared foreign keys are:

- `sales.customerId → customers.id` (nullable child column).
- `sale_lines.saleId → sales.id`; `sale_lines.productId → products.id`.
- `payments.saleId → sales.id`.
- `purchases.supplierId → suppliers.id` (nullable child column).
- `purchase_lines.purchaseId → purchases.id`; `purchase_lines.productId → products.id`.
- `supplier_payments.purchaseId → purchases.id`.
- Customer/supplier opening-balance payment rows reference their corresponding customer/supplier.
- `stock_movements.productId → products.id`.
- `sales_returns.saleId → sales.id`.
- `sale_return_lines.returnId → sales_returns.id`; `sale_return_lines.productId → products.id`.
- `purchase_returns.purchaseId → purchases.id`.
- `purchase_return_lines.returnId → purchase_returns.id`; `purchase_return_lines.purchaseLineId → purchase_lines.id`; `purchase_return_lines.productId → products.id`.
- `production_batches.productId → products.id`.
- `production_consumptions.batchId → production_batches.id`; `production_consumptions.productId → products.id`.
- `product_barcodes.productId → products.id`.

Important missing constraints visible in the declarations:

1. `ProductEntity.supplierId` has an index but no declared foreign key to `suppliers.id`.
2. `SaleReturnLineEntity.saleLineId` has an index but no declared foreign key to `sale_lines.id`. Therefore Room/SQLite does not enforce that a returned sale line exists or belongs to the sale referenced by the return header.
3. `CustomerOpeningBalancePaymentEntity.reversalOfPaymentId` and `SupplierOpeningBalancePaymentEntity.reversalOfPaymentId` have unique indexes but no declared self-referencing foreign keys.
4. The current declarations do not include tenant or branch ownership columns, composite foreign keys, or tenant/branch-consistent parent keys.

### Implications for Enterprise design

- Do not simply add `tenantId` to each entity and retain the current single-column foreign keys. The target schema must use ownership-aware candidate keys and composite references where parent/child ownership must match.
- Decide whether barcode uniqueness is tenant-wide or branch-specific before replacing the current global NOCASE primary key. Preserve normalization/collation semantics deliberately.
- Decide the intended scope of SKU, customer/supplier document, external idempotency references, reversal references, production operation IDs, and closing period keys before creating replacement indexes.
- Review whether the missing supplier and sale-line references are intentional legacy behavior or integrity gaps. Any new constraints require migration preflight against existing rows; do not silently reject or rewrite legacy data.
- Add negative migration/database tests for missing parents, cross-tenant parent references, cross-branch parent references, duplicate scoped identifiers, case-variant barcodes, orphan supplier IDs, and orphan returned sale-line IDs.

**Verification boundary:** this is a static inspection of the Room entity annotations. It does not prove that every DAO write path validates these relationships, nor does it inspect generated SQLite schema, historical migration outcomes, or runtime database contents. Those remain separate audit tasks. No application code or database schema was changed.

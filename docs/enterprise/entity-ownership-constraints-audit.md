# Enterprise entity ownership and relational constraint audit

- Branch: `enterprise-development`
- Source: `android/app/src/main/java/com/gestiopro/app/data/local/Entities.kt`
- Entities extracted: **23**
- Scope: static Room annotation review; no schema migration or runtime tests executed.

## Current entity map

| Table | Entity | Current foreign keys | Current indexes |
|---|---|---|---|
| `customers` | `CustomerEntity` | None | `value = ["document"], unique = true` |
| `products` | `ProductEntity` | None | `value = ["sku"], unique = true`<br>`value = ["supplierId"]` |
| `sales` | `SaleEntity` | id ← customerId → CustomerEntity | `"customerId"`<br>`"createdAt"`<br>`"status"`<br>`"dueAt"` |
| `sale_lines` | `SaleLineEntity` | id ← saleId → SaleEntity<br>id ← productId → ProductEntity | `"saleId"`<br>`"productId"` |
| `payments` | `PaymentEntity` | id ← saleId → SaleEntity | `"saleId"`<br>`"paidAt"`<br>`value = ["externalReference"], unique = true` |
| `suppliers` | `SupplierEntity` | None | `value = ["document"], unique = true` |
| `purchases` | `PurchaseEntity` | id ← supplierId → SupplierEntity | `"supplierId"`<br>`"createdAt"`<br>`"status"`<br>`"dueAt"` |
| `purchase_lines` | `PurchaseLineEntity` | id ← purchaseId → PurchaseEntity<br>id ← productId → ProductEntity | `"purchaseId"`<br>`"productId"` |
| `supplier_payments` | `SupplierPaymentEntity` | id ← purchaseId → PurchaseEntity | `"purchaseId"`<br>`"paidAt"`<br>`value = ["externalReference"], unique = true` |
| `customer_opening_balance_payments` | `CustomerOpeningBalancePaymentEntity` | id ← customerId → CustomerEntity | `"customerId"`<br>`"paidAt"`<br>`value = ["externalReference"], unique = true`<br>`value = ["reversalOfPaymentId"], unique = true` |
| `supplier_opening_balance_payments` | `SupplierOpeningBalancePaymentEntity` | id ← supplierId → SupplierEntity | `"supplierId"`<br>`"paidAt"`<br>`value = ["externalReference"], unique = true`<br>`value = ["reversalOfPaymentId"], unique = true` |
| `stock_movements` | `StockMovementEntity` | id ← productId → ProductEntity | `"productId"`<br>`"createdAt"`<br>`"sourceId"` |
| `sales_returns` | `SaleReturnEntity` | id ← saleId → SaleEntity | `"saleId"`<br>`"createdAt"` |
| `sale_return_lines` | `SaleReturnLineEntity` | id ← returnId → SaleReturnEntity<br>id ← productId → ProductEntity | `"returnId"`<br>`"productId"`<br>`"saleLineId"` |
| `purchase_returns` | `PurchaseReturnEntity` | id ← purchaseId → PurchaseEntity | `"purchaseId"`<br>`"createdAt"` |
| `purchase_return_lines` | `PurchaseReturnLineEntity` | id ← returnId → PurchaseReturnEntity<br>id ← purchaseLineId → PurchaseLineEntity<br>id ← productId → ProductEntity | `"returnId"`<br>`"purchaseLineId"`<br>`"productId"` |
| `period_closings` | `PeriodClosingEntity` | None | `value = ["month"], unique = true` |
| `cash_opening_balances` | `CashOpeningBalanceEntity` | None | `value = ["businessDate", "createdAt"]` |
| `bank_opening_balances` | `BankOpeningBalanceEntity` | None | `value = ["businessDate", "createdAt"]` |
| `expenses` | `ExpenseEntity` | None | `"occurredAt"`<br>`"category"` |
| `production_batches` | `ProductionBatchEntity` | id ← productId → ProductEntity | `value = ["operationId"], unique = true`<br>`"productId"`<br>`"createdAt"` |
| `production_consumptions` | `ProductionConsumptionEntity` | id ← batchId → ProductionBatchEntity<br>id ← productId → ProductEntity | `"batchId"`<br>`"productId"` |
| `product_barcodes` | `ProductBarcodeEntity` | id ← productId → ProductEntity | `value = ["productId"]` |

## Enterprise constraint gaps

1. The current primary keys are generally single-column IDs; foreign keys point only to parent IDs. They do not prove that parent and child share a tenant or branch.
2. Unique indexes on customer/supplier documents, product SKU, payment external references, reversal references, period month, production operation ID, and barcode primary key currently operate globally (or globally within the table). Enterprise must intentionally scope each key by tenant and, where relevant, branch.
3. Sale/purchase return lines point to both a return aggregate and an original line/product, but the current schema does not enforce that those references resolve to the same original transaction, tenant, or branch.
4. Inventory movements reference a product only; they have no branch key. Product stock and cost are currently held on the product record, which cannot represent independent branch balances.
5. Cash/bank opening balances and period closings lack tenant and branch ownership columns. Their unique/date semantics must be defined per tenant and branch.
6. A migration cannot safely add ownership columns without a preflight tenant/branch assignment, composite unique parent keys, composite foreign keys, backfill validation, and post-migration reconciliation.

## Proposed ownership direction

- Tenant-wide master data (candidate): customers, suppliers, products, product barcodes. This remains a policy decision; if master data is branch-local, use explicit ownership accordingly.
- Branch-owned operational data: sales, sale lines, payments, purchases, purchase lines, supplier payments, stock movements, returns and their lines, expenses, production batches/consumptions, cash opening balances, and period closings.
- Bank opening balances require an explicit treasury model: company-wide bank account or branch-assigned bank account. Do not infer from current table structure.
- All child rows must carry or inherit a verifiable ownership path, and composite foreign keys must prevent cross-scope links.
- Branch inventory must be represented independently from the product catalog, keyed by tenant + branch + product, with an append-only movement ledger.

## Required next validation

- Compare this annotation map with the exported Room schema JSON for version 28; annotations alone do not establish the exact deployed SQLite constraints.
- Enumerate every unique index and decide whether uniqueness is tenant-wide or branch-local.
- Add negative fixtures proving that a child cannot reference a parent from another tenant or branch.
- Design the migration from schema 28 with exact row counts, ID preservation, and opening inventory reconciliation.

## Non-changes

No entity, DAO, Room schema, migration, backup, UI, business logic, or other Git branch was modified. This document is design/audit only.

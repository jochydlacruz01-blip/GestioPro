# Enterprise DAO query scope matrix

- Branch: `enterprise-development`
- Source commit audited: `548b1bd3af82c732ae29c4cf9bb06ce39a62a695`
- Source: `android/app/src/main/java/com/gestiopro/app/data/local/GestionProDao.kt`
- Explicit `@Query` methods extracted: **143**
- Explicit `@Transaction open suspend` methods extracted: **30**
- Audit type: static source extraction; no runtime authorization or isolation tests were executed.

## Executive result

The current DAO remains a single-business/local persistence layer. Its SQL and method signatures do not establish an authenticated tenant or authorized branch context. Filtering by a business object ID is not tenant authorization. Every Enterprise read/write must use a validated immutable context and enforce ownership in both domain/backend checks and relational constraints.

The inventory below lists each extracted query method. Table and predicate detection is lexical and may not fully model CTEs, nested subqueries, or dynamic SQL; review the complete source before implementation.

## Query inventory

| # | DAO method | Tables detected | Predicate columns detected | Required Enterprise scope |
|---:|---|---|---|---|
| 1 | `financialOperationCount` | products, sale_lines, purchase_lines, sales, purchases, payments, supplier_payments, customer_opening_balance_payments, supplier_opening_balance_payments, stock_movements, sales_returns, sale_return_lines, purchase_returns, purchase_return_lines, period_closings, cash_opening_balances, bank_opening_balances, expenses, production_batches, production_consumptions, customers, suppliers | none detected | Tenant + authorized branch; validate parent/child scope. |
| 2 | `productionBatchesPage` | production_batches | none detected | Tenant + authorized branch; validate parent/child scope. |
| 3 | `productionBatchByOperationId` | production_batches | operationId | Tenant + authorized branch; validate parent/child scope. |
| 4 | `productionBatchCount` | production_batches | none detected | Tenant + authorized branch; validate parent/child scope. |
| 5 | `updateProductStockAndCost` | products | id, active | Tenant/company scope; catalog sharing policy must be explicit. |
| 6 | `productionConsumptionsForBatch` | production_consumptions | batchId | Tenant + authorized branch; validate parent/child scope. |
| 7 | `findActiveProductByBarcode` | product_barcodes, products | b.barcode, p.active | Tenant/company scope; catalog sharing policy must be explicit. |
| 8 | `productBarcodes` | product_barcodes | productId | Tenant/company scope; catalog sharing policy must be explicit. |
| 9 | `productIdForBarcode` | product_barcodes | barcode | Tenant/company scope; catalog sharing policy must be explicit. |
| 10 | `customerOpeningBalancePaymentsTotal` | customer_opening_balance_payments | customerId | Tenant/company scope; catalog sharing policy must be explicit. |
| 11 | `supplierOpeningBalancePaymentsTotal` | supplier_opening_balance_payments | supplierId | Tenant/company scope; catalog sharing policy must be explicit. |
| 12 | `customerOpeningBalancePaymentCount` | customer_opening_balance_payments | customerId | Tenant/company scope; catalog sharing policy must be explicit. |
| 13 | `supplierOpeningBalancePaymentCount` | supplier_opening_balance_payments | supplierId | Tenant/company scope; catalog sharing policy must be explicit. |
| 14 | `customerOpeningBalancePaymentHistory` | customer_opening_balance_payments | customerId | Tenant/company scope; catalog sharing policy must be explicit. |
| 15 | `supplierOpeningBalancePaymentHistory` | supplier_opening_balance_payments | supplierId | Tenant/company scope; catalog sharing policy must be explicit. |
| 16 | `customerOpeningBalancePaymentById` | customer_opening_balance_payments | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 17 | `customerOpeningBalancePaymentByExternalReference` | customer_opening_balance_payments | externalReference | Tenant/company scope; catalog sharing policy must be explicit. |
| 18 | `supplierOpeningBalancePaymentById` | supplier_opening_balance_payments | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 19 | `supplierOpeningBalancePaymentByExternalReference` | supplier_opening_balance_payments | externalReference | Tenant/company scope; catalog sharing policy must be explicit. |
| 20 | `customerOpeningBalancePaymentReversalCount` | customer_opening_balance_payments | reversalOfPaymentId | Tenant/company scope; catalog sharing policy must be explicit. |
| 21 | `customerOpeningBalancePaymentReversalByPaymentId` | customer_opening_balance_payments | reversalOfPaymentId | Tenant/company scope; catalog sharing policy must be explicit. |
| 22 | `supplierOpeningBalancePaymentReversalCount` | supplier_opening_balance_payments | reversalOfPaymentId | Tenant/company scope; catalog sharing policy must be explicit. |
| 23 | `supplierOpeningBalancePaymentReversalByPaymentId` | supplier_opening_balance_payments | reversalOfPaymentId | Tenant/company scope; catalog sharing policy must be explicit. |
| 24 | `cashOpeningBalanceOperationCount` | cash_opening_balances | id | Tenant + authorized branch; validate parent/child scope. |
| 25 | `cashOpeningBalanceById` | cash_opening_balances | id | Tenant + authorized branch; validate parent/child scope. |
| 26 | `cashOpeningBalancesForDate` | cash_opening_balances | businessDate | Tenant + authorized branch; validate parent/child scope. |
| 27 | `cashOpeningBalancesPage` | cash_opening_balances | none detected | Tenant + authorized branch; validate parent/child scope. |
| 28 | `bankOpeningBalanceOperationCount` | bank_opening_balances | id | Tenant + authorized branch; validate parent/child scope. |
| 29 | `bankOpeningBalanceById` | bank_opening_balances | id | Tenant + authorized branch; validate parent/child scope. |
| 30 | `bankOpeningBalancesForDate` | bank_opening_balances | businessDate | Tenant + authorized branch; validate parent/child scope. |
| 31 | `bankOpeningBalancesPage` | bank_opening_balances | none detected | Tenant + authorized branch; validate parent/child scope. |
| 32 | `expenseOperationCount` | expenses | id | Tenant + authorized branch; validate parent/child scope. |
| 33 | `updateCustomerDetails` | customers | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 34 | `updateCustomerOpeningBalance` | customers | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 35 | `setCustomerActive` | customers | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 36 | `updateSupplierDetails` | suppliers | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 37 | `updateSupplierOpeningBalance` | suppliers | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 38 | `setSupplierActive` | suppliers | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 39 | `updateProductRecord` | products | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 40 | `setProductActive` | products | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 41 | `periodClosingForMonth` | period_closings | month | Tenant + authorized branch; validate parent/child scope. |
| 42 | `allPeriodClosings` | period_closings | none detected | Tenant + authorized branch; validate parent/child scope. |
| 43 | `closedPeriodCountForDate` | period_closings | month | Tenant + authorized branch; validate parent/child scope. |
| 44 | `periodProfit` | sales, stock_movements, sale_lines, sales_returns, sale_return_lines | s.createdAt, EX, sm2.sourceId, sm2.movementType, sr.createdAt, movementType, sm.createdAt, sl.costSnapshotKnown, srl.condition, sm.movementType | Tenant + authorized branch; validate parent/child scope. |
| 45 | `expensesBetween` | expenses | occurredAt, voidedAt | Tenant + authorized branch; validate parent/child scope. |
| 46 | `voidedExpensesBetween` | expenses | occurredAt, voidedAt | Tenant + authorized branch; validate parent/child scope. |
| 47 | `expenseById` | expenses | id | Tenant + authorized branch; validate parent/child scope. |
| 48 | `markExpenseVoided` | expenses | id, voidedAt | Tenant + authorized branch; validate parent/child scope. |
| 49 | `expensesTotalBetween` | expenses | occurredAt, voidedAt | Tenant + authorized branch; validate parent/child scope. |
| 50 | `monthlySalesTotals` | sales, stock_movements, sales_returns | EX, sm.sourceId, sm.movementType, movementType | Tenant + authorized branch; validate parent/child scope. |
| 51 | `monthlyExpenseTotals` | expenses | voidedAt | Tenant + authorized branch; validate parent/child scope. |
| 52 | `monthlyPurchaseTotals` | purchases, stock_movements, purchase_returns | EX, sm.sourceId, sm.movementType, movementType | Tenant + authorized branch; validate parent/child scope. |
| 53 | `decrementStockIfAvailable` | products | id, active, stockMilliUnits | Tenant/company scope; catalog sharing policy must be explicit. |
| 54 | `incrementStockIfActive` | products | id, active | Tenant/company scope; catalog sharing policy must be explicit. |
| 55 | `updateProductCostIfActive` | products | id, active | Tenant/company scope; catalog sharing policy must be explicit. |
| 56 | `updateProductCostForReturn` | products | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 57 | `productDemandBetween` | sales, sale_lines, stock_movements, sales_returns, sale_return_lines | s.createdAt, EX, sm2.sourceId, sm2.movementType, sm.sourceId, sm.movementType, sm.createdAt, sr.createdAt, srl.condition | Tenant + authorized branch; validate parent/child scope. |
| 58 | `periodReport` | sales, stock_movements, sales_returns, payments, customer_opening_balance_payments, purchases, purchase_returns, supplier_payments, supplier_opening_balance_payments, expenses, customers, suppliers, cash_opening_balances | s.createdAt, EX, sm2.sourceId, sm2.movementType, createdAt, movementType, sm.createdAt, paidAt, p.createdAt, occurredAt, voidedAt, settlement, p.saleId, p.paidAt, sr.saleId, sr.settlement, sr.createdAt, sm.sourceId, sm.movementType, c.openingBalanceCents, pay.paidAt, sp.purchaseId, sp.paidAt, pr.purchaseId, pr.settlement, pr.createdAt, s.openingBalanceCents, businessDate | Tenant + authorized branch; validate parent/child scope. |
| 59 | `bankBalanceAt` | bank_opening_balances, payments, opening, customer_opening_balance_payments, supplier_payments, supplier_opening_balance_payments, expenses, sales_returns, purchase_returns, movements | businessDate, paidAt, occurredAt, voidedAt, createdAt, settlement | Tenant + authorized branch; validate parent/child scope. |
| 60 | `bankMovementsBetween` | bank_opening_balances, payments, sales, customers, opening, customer_opening_balance_payments, supplier_payments, purchases, suppliers, supplier_opening_balance_payments, expenses, sales_returns, purchase_returns, movements, balances | businessDate, pay.paidAt, e.occurredAt, e.voidedAt, ret.settlement, ret.createdAt, previousMovement.occurredAt, previousMovement.operationType, previousMovement.referenceId, occurredAt | Tenant + authorized branch; validate parent/child scope. |
| 61 | `periodTransactionsPage` | payments, stock_movements, sales_returns, sales, customers, sale_lines, supplier_payments, purchase_returns, purchases, suppliers, purchase_lines, production_consumptions, products, production_batches, sale_return_lines, purchase_return_lines, customer_opening_balance_payments, supplier_opening_balance_payments, expenses | initialPay.saleId, initialPay.amountCents, cancel.sourceId, cancel.movementType, cancel.createdAt, pay.saleId, pay.paidAt, ret.saleId, ret.settlement, ret.createdAt, s.createdAt, pay.purchaseId, ret.purchaseId, p.createdAt, pc.batchId, pb.createdAt, movementType, createdAt, sr.createdAt, pr.createdAt, e.voidedAt, e.occurredAt | Tenant + authorized branch; validate parent/child scope. |
| 62 | `recentBusinessActivities` | payments, sales, customers, purchases, suppliers, customer_opening_balance_payments, supplier_payments, supplier_opening_balance_payments, expenses, sales_returns, purchase_returns, production_batches, products, stock_movements | initialPay.saleId, initialPay.amountCents, e.voidedAt, movementType, sm.movementType | Tenant + authorized branch; validate parent/child scope. |
| 63 | `customerAccountStatement` | customers, customer_opening_balance_payments, sales, stock_movements, payments, sales_returns | c.id, c.openingBalanceCents, pay.customerId, s.customerId, EX, sm.sourceId, sm.movementType, ret.settlement, movementType | Tenant + authorized branch; validate parent/child scope. |
| 64 | `supplierAccountStatement` | suppliers, supplier_opening_balance_payments, purchases, stock_movements, supplier_payments, purchase_returns | s.id, s.openingBalanceCents, pay.supplierId, p.supplierId, EX, sm.sourceId, sm.movementType, ret.settlement, movementType | Tenant + authorized branch; validate parent/child scope. |
| 65 | `openCustomerOpeningBalances` | customers, customer_opening_balance_payments | none detected | Tenant/company scope; catalog sharing policy must be explicit. |
| 66 | `openSupplierOpeningBalances` | suppliers, supplier_opening_balance_payments | none detected | Tenant/company scope; catalog sharing policy must be explicit. |
| 67 | `findCustomer` | customers | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 68 | `findSupplier` | suppliers | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 69 | `findProduct` | products | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 70 | `findPurchase` | purchases | id | Tenant + authorized branch; validate parent/child scope. |
| 71 | `findSale` | sales | id | Tenant + authorized branch; validate parent/child scope. |
| 72 | `paymentsForSale` | payments | saleId | Tenant + authorized branch; validate parent/child scope. |
| 73 | `allCustomers` | customers | none detected | Tenant/company scope; catalog sharing policy must be explicit. |
| 74 | `recentlySoldProducts` | products, sale_lines, sales | p.active | Tenant + authorized branch; validate parent/child scope. |
| 75 | `activeProducts` | products | active | Tenant/company scope; catalog sharing policy must be explicit. |
| 76 | `allProducts` | products | none detected | Tenant/company scope; catalog sharing policy must be explicit. |
| 77 | `openReceivables` | sales | balanceCents | Tenant + authorized branch; validate parent/child scope. |
| 78 | `overdueReceivables` | sales | balanceCents, dueAt | Tenant + authorized branch; validate parent/child scope. |
| 79 | `receivablesAging` | sales, customers, customer_opening_balance_payments | s.balanceCents, pay.customerId, pay.paidAt, c.openingBalanceCents | Tenant + authorized branch; validate parent/child scope. |
| 80 | `payablesAging` | supplier_payments, purchases, suppliers, supplier_opening_balance_payments | pay.purchaseId, pay.paidAt, p.totalCents, pay.supplierId, s.openingBalanceCents | Tenant + authorized branch; validate parent/child scope. |
| 81 | `openPayables` | purchases | balanceCents | Tenant + authorized branch; validate parent/child scope. |
| 82 | `supplierPaymentsForPurchase` | supplier_payments | purchaseId | Tenant + authorized branch; validate parent/child scope. |
| 83 | `supplierPaymentById` | supplier_payments | id | Tenant + authorized branch; validate parent/child scope. |
| 84 | `supplierPaymentByExternalReference` | supplier_payments | externalReference | Tenant + authorized branch; validate parent/child scope. |
| 85 | `allSupplierPaymentsForSupplier` | supplier_payments, purchases | p.supplierId | Tenant + authorized branch; validate parent/child scope. |
| 86 | `supplierPaymentReferenceCount` | supplier_payments | externalReference | Tenant + authorized branch; validate parent/child scope. |
| 87 | `paymentHistoryForSale` | payments | saleId | Tenant + authorized branch; validate parent/child scope. |
| 88 | `allPaymentsForCustomer` | payments, sales | sale.customerId | Tenant + authorized branch; validate parent/child scope. |
| 89 | `saleById` | sales | id | Tenant + authorized branch; validate parent/child scope. |
| 90 | `saleReturnCount` | sales_returns | saleId | Tenant + authorized branch; validate parent/child scope. |
| 91 | `saleReturnById` | sales_returns | id | Tenant + authorized branch; validate parent/child scope. |
| 92 | `saleReturnLinesById` | sale_return_lines | returnId | Tenant + authorized branch; validate parent/child scope. |
| 93 | `saleReturnsForSale` | sales_returns | saleId | Tenant + authorized branch; validate parent/child scope. |
| 94 | `salePaymentCount` | payments | saleId | Tenant + authorized branch; validate parent/child scope. |
| 95 | `purchasePaymentCount` | supplier_payments | purchaseId | Tenant + authorized branch; validate parent/child scope. |
| 96 | `purchaseLinesForPurchase` | purchase_lines | purchaseId | Tenant + authorized branch; validate parent/child scope. |
| 97 | `purchaseLineById` | purchase_lines | id | Tenant + authorized branch; validate parent/child scope. |
| 98 | `returnedQuantityForPurchaseLine` | purchase_return_lines | purchaseLineId | Tenant + authorized branch; validate parent/child scope. |
| 99 | `returnedAmountForPurchaseLine` | purchase_return_lines | purchaseLineId | Tenant + authorized branch; validate parent/child scope. |
| 100 | `purchaseReturnCount` | purchase_returns | purchaseId | Tenant + authorized branch; validate parent/child scope. |
| 101 | `purchaseReturnById` | purchase_returns | id | Tenant + authorized branch; validate parent/child scope. |
| 102 | `purchaseReturnLinesById` | purchase_return_lines | returnId | Tenant + authorized branch; validate parent/child scope. |
| 103 | `purchaseReturnsForPurchase` | purchase_returns | purchaseId | Tenant + authorized branch; validate parent/child scope. |
| 104 | `applyReturnToPurchase` | purchases | id | Tenant + authorized branch; validate parent/child scope. |
| 105 | `markSaleCancelled` | sales | id | Tenant + authorized branch; validate parent/child scope. |
| 106 | `markPurchaseCancelled` | purchases | id | Tenant + authorized branch; validate parent/child scope. |
| 107 | `purchaseCostMovements` | stock_movements | sourceId, movementType | Tenant + authorized branch; validate parent/child scope. |
| 108 | `hasLaterStockMovement` | stock_movements | later.productId, later.rowid, original.id, EX, originalSale.sourceId, originalSale.productId, originalSale.movementType, originalSale.rowid | Tenant + authorized branch; validate parent/child scope. |
| 109 | `restoreProductCost` | products | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 110 | `addStockForReversal` | products | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 111 | `subtractStockForReversal` | products | id, stockMilliUnits | Tenant/company scope; catalog sharing policy must be explicit. |
| 112 | `purchaseById` | purchases | id | Tenant + authorized branch; validate parent/child scope. |
| 113 | `salesPage` | sales | none detected | Tenant + authorized branch; validate parent/child scope. |
| 114 | `salesCount` | sales | none detected | Tenant + authorized branch; validate parent/child scope. |
| 115 | `salesForReturnSelection` | sales | none detected | Tenant + authorized branch; validate parent/child scope. |
| 116 | `totalReceivablesCents` | sales | none detected | Tenant + authorized branch; validate parent/child scope. |
| 117 | `allSuppliers` | suppliers | none detected | Tenant/company scope; catalog sharing policy must be explicit. |
| 118 | `purchasesPage` | purchases | none detected | Tenant + authorized branch; validate parent/child scope. |
| 119 | `purchasesCount` | purchases | none detected | Tenant + authorized branch; validate parent/child scope. |
| 120 | `purchasesForReturnSelection` | purchases | none detected | Tenant + authorized branch; validate parent/child scope. |
| 121 | `updateSalePayment` | sales | id | Tenant + authorized branch; validate parent/child scope. |
| 122 | `updatePurchasePayment` | purchases | id | Tenant + authorized branch; validate parent/child scope. |
| 123 | `dashboardSummary` | sales, stock_movements, sales_returns, customers, customer_opening_balance_payments, purchases, suppliers, supplier_opening_balance_payments, products | EX, sm.sourceId, sm.movementType, movementType, active | Tenant + authorized branch; validate parent/child scope. |
| 124 | `paymentById` | payments | id | Tenant + authorized branch; validate parent/child scope. |
| 125 | `paymentByExternalReference` | payments | externalReference | Tenant + authorized branch; validate parent/child scope. |
| 126 | `paymentReferenceCount` | payments | externalReference | Tenant + authorized branch; validate parent/child scope. |
| 127 | `saleLinesForSale` | sale_lines | saleId | Tenant + authorized branch; validate parent/child scope. |
| 128 | `saleLineById` | sale_lines | id | Tenant + authorized branch; validate parent/child scope. |
| 129 | `returnedQuantityForSaleLine` | sale_return_lines | saleLineId | Tenant + authorized branch; validate parent/child scope. |
| 130 | `totalReturnsForSale` | sales_returns | saleId | Tenant + authorized branch; validate parent/child scope. |
| 131 | `returnedAmountForSaleLine` | sale_return_lines | saleLineId | Tenant + authorized branch; validate parent/child scope. |
| 132 | `addReturnedStock` | products | id | Tenant/company scope; catalog sharing policy must be explicit. |
| 133 | `applyReturnToSale` | sales | id | Tenant + authorized branch; validate parent/child scope. |
| 134 | `saleReturnLinesForReturn` | sale_return_lines | returnId | Tenant + authorized branch; validate parent/child scope. |
| 135 | `setProductStock` | products | id, active | Tenant/company scope; catalog sharing policy must be explicit. |
| 136 | `stockMovementsForProduct` | stock_movements | productId | Tenant + authorized branch; validate parent/child scope. |
| 137 | `cancellationMovements` | stock_movements | sourceId, movementType | Tenant + authorized branch; validate parent/child scope. |
| 138 | `recentStockMovements` | stock_movements | none detected | Tenant + authorized branch; validate parent/child scope. |
| 139 | `stockMovementsPage` | stock_movements | none detected | Tenant + authorized branch; validate parent/child scope. |
| 140 | `stockMovementCount` | stock_movements | none detected | Tenant + authorized branch; validate parent/child scope. |
| 141 | `inventoryMovementsReport` | stock_movements, products | sm.createdAt, sm.productId | Tenant + authorized branch; validate parent/child scope. |
| 142 | `adjustmentOperationCount` | stock_movements | movementType, sourceId | Tenant + authorized branch; validate parent/child scope. |
| 143 | `adjustmentMovementsByOperationId` | stock_movements | movementType, sourceId | Tenant + authorized branch; validate parent/child scope. |

## Transaction method inventory

1. `createProductWithOpeningStock` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
2. `reverseCustomerOpeningBalancePayment` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
3. `reverseSupplierOpeningBalancePayment` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
4. `registerCustomerOpeningBalancePayment` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
5. `registerSupplierOpeningBalancePayment` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
6. `recordCashOpeningBalance` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
7. `recordBankOpeningBalance` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
8. `updateCustomerWithOpeningBalance` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
9. `updateSupplierWithOpeningBalance` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
10. `updateProductDetails` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
11. `closePeriod` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
12. `voidExpense` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
13. `recordExpense` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
14. `registerProductBarcode` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
15. `reverseSupplierPayment` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
16. `purchaseLineNetAmountCents` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
17. `createSaleWithLines` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
18. `cancelUnpaidSale` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
19. `cancelUnpaidPurchase` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
20. `createPurchaseWithLines` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
21. `createPurchaseReturn` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
22. `createSaleWithInitialPayment` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
23. `createPurchaseWithInitialPayment` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
24. `registerSupplierPayment` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
25. `registerPayment` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
26. `reverseSalePayment` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
27. `saleLineNetAmountCents` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
28. `createSaleReturn` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
29. `adjustStock` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.
30. `registerProductionBatch` — Room atomicity is not authorization. Require tenant context, branch context where applicable, parent ownership validation, idempotency, and atomic audit/outbox writes.

## Mandatory controls before Enterprise activation

1. **Authenticated context:** every use case receives a server-validated tenant context; branch operations require an authorized branch context. Never trust caller-supplied IDs as proof of membership.
2. **Composite ownership constraints:** tenant-owned records need tenant-scoped unique keys; child foreign keys must include ownership keys so cross-tenant references are impossible at the database layer.
3. **Parent-child validation:** sale lines, payments and returns must belong to the same tenant and branch as their sale; purchase and production children follow the same rule.
4. **Catalog policy:** explicitly decide tenant-wide vs branch-local customers, suppliers, products and barcodes. Re-scope current global unique indexes accordingly.
5. **Branch inventory:** do not treat `ProductEntity.stockMilliUnits` as Enterprise stock. Use tenant + branch + product balances and an append-only movement ledger.
6. **Scoped aggregates:** dashboard, cash/bank, period closing, receivables/payables and exports must run within one authorized scope and consistent snapshot.
7. **Scoped idempotency:** operation IDs and external references must be unique within their intended tenant/scope.
8. **Audit and sync outbox:** sensitive writes append immutable audit and outbox records atomically; retries cannot duplicate business effects.
9. **Forward-only migration:** preserve Room schema 28 history; explicitly provision tenant/initial branch and reconcile legacy inventory. Never silently assign legacy data.
10. **Negative tests:** test cross-tenant and cross-branch reads/writes, revoked membership, role denial, replay, concurrency, and rollback for each query family.

## Limits

- This is a source-level inventory, not proof of runtime behavior or complete semantic call-graph coverage.
- It covers explicit `@Query` declarations and explicit open suspend transaction methods; `@Insert`, `@Update`, `@Delete`, raw SQL elsewhere, and indirect call paths require separate review.
- No code, Room schema, migration, UI, authentication, backup format, or other branch was changed by this audit.

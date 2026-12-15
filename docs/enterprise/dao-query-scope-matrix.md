# Enterprise DAO query and transaction scope matrix

**Branch:** `enterprise-development`  
**Source:** `android/app/src/main/java/com/gestiopro/app/data/local/GestionProDao.kt`  
**Source blob:** `5fbecf6a112c4a97c5d29af19ca30f65612329cb`  
**Method:** extracción estática de declaraciones Room `@Query` y `@Transaction`. Inventario inicial; no sustituye la revisión semántica de cuerpos, callers ni comportamiento en ejecución.

## Hallazgo principal

El DAO mantiene alcance local/global de una sola empresa. Las consultas no deben considerarse seguras para multiempresa: no reciben contexto autenticado de tenant/sucursal ni aplican predicados de aislamiento. Las transacciones garantizan atomicidad, pero no autorización ni aislamiento.

## Frecuencia de referencias SQL

| Tabla | Referencias |
|---|---:|
| `balances` | 1 |
| `bank_opening_balances` | 7 |
| `cash_opening_balances` | 6 |
| `customer_opening_balance_payments` | 17 |
| `customers` | 14 |
| `expenses` | 13 |
| `movements` | 2 |
| `opening` | 2 |
| `payments` | 14 |
| `period_closings` | 4 |
| `product_barcodes` | 3 |
| `production_batches` | 6 |
| `production_consumptions` | 3 |
| `products` | 22 |
| `purchase_lines` | 4 |
| `purchase_return_lines` | 5 |
| `purchase_returns` | 11 |
| `purchases` | 19 |
| `sale_lines` | 7 |
| `sale_return_lines` | 8 |
| `sales` | 24 |
| `sales_returns` | 15 |
| `stock_movements` | 21 |
| `supplier_opening_balance_payments` | 17 |
| `supplier_payments` | 14 |
| `suppliers` | 14 |

## Inventario de operaciones

| Tipo | Método | Tablas detectadas en SQL | Evaluación actual | Requisito Enterprise |
|---|---|---|---|---|
| Query | `financialOperationCount` | `products`, `sale_lines`, `purchase_lines`, `sales`, `purchases`, `payments`, `supplier_payments`, `customer_opening_balance_payments`, `supplier_opening_balance_payments`, `stock_movements`, `sales_returns`, `sale_return_lines`, `purchase_returns`, `purchase_return_lines`, `period_closings`, `cash_opening_balances`, `bank_opening_balances`, `expenses`, `production_batches`, `production_consumptions`, `customers`, `suppliers` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `productionBatchesPage` | `production_batches` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `productionBatchByOperationId` | `production_batches` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `productionBatchCount` | `production_batches` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `updateProductStockAndCost` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `productionConsumptionsForBatch` | `production_consumptions` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `findActiveProductByBarcode` | `product_barcodes`, `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `productBarcodes` | `product_barcodes` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `productIdForBarcode` | `product_barcodes` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `createProductWithOpeningStock` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `customerOpeningBalancePaymentsTotal` | `customer_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierOpeningBalancePaymentsTotal` | `supplier_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `customerOpeningBalancePaymentCount` | `customer_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierOpeningBalancePaymentCount` | `supplier_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `customerOpeningBalancePaymentHistory` | `customer_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierOpeningBalancePaymentHistory` | `supplier_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `customerOpeningBalancePaymentById` | `customer_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `customerOpeningBalancePaymentByExternalReference` | `customer_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierOpeningBalancePaymentById` | `supplier_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierOpeningBalancePaymentByExternalReference` | `supplier_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `customerOpeningBalancePaymentReversalCount` | `customer_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `customerOpeningBalancePaymentReversalByPaymentId` | `customer_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierOpeningBalancePaymentReversalCount` | `supplier_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierOpeningBalancePaymentReversalByPaymentId` | `supplier_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `reverseCustomerOpeningBalancePayment` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `reverseSupplierOpeningBalancePayment` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `registerCustomerOpeningBalancePayment` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `registerSupplierOpeningBalancePayment` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `cashOpeningBalanceOperationCount` | `cash_opening_balances` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `cashOpeningBalanceById` | `cash_opening_balances` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `cashOpeningBalancesForDate` | `cash_opening_balances` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `cashOpeningBalancesPage` | `cash_opening_balances` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `recordCashOpeningBalance` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `bankOpeningBalanceOperationCount` | `bank_opening_balances` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `bankOpeningBalanceById` | `bank_opening_balances` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `bankOpeningBalancesForDate` | `bank_opening_balances` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `bankOpeningBalancesPage` | `bank_opening_balances` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `recordBankOpeningBalance` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `expenseOperationCount` | `expenses` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `updateCustomerDetails` | `customers` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `updateCustomerOpeningBalance` | `customers` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `updateCustomerWithOpeningBalance` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `setCustomerActive` | `customers` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `updateSupplierDetails` | `suppliers` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `updateSupplierOpeningBalance` | `suppliers` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `updateSupplierWithOpeningBalance` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `setSupplierActive` | `suppliers` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `updateProductRecord` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `updateProductDetails` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `setProductActive` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `periodClosingForMonth` | `period_closings` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `allPeriodClosings` | `period_closings` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `closedPeriodCountForDate` | `period_closings` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `periodProfit` | `sales`, `stock_movements`, `sale_lines`, `sales_returns`, `sale_return_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `closePeriod` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `expensesBetween` | `expenses` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `voidedExpensesBetween` | `expenses` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `expenseById` | `expenses` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `markExpenseVoided` | `expenses` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `expensesTotalBetween` | `expenses` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `monthlySalesTotals` | `sales`, `stock_movements`, `sales_returns` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `monthlyExpenseTotals` | `expenses` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `monthlyPurchaseTotals` | `purchases`, `stock_movements`, `purchase_returns` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `voidExpense` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `recordExpense` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `decrementStockIfAvailable` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `incrementStockIfActive` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `updateProductCostIfActive` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `updateProductCostForReturn` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `productDemandBetween` | `sales`, `sale_lines`, `stock_movements`, `sales_returns`, `sale_return_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `periodReport` | `sales`, `stock_movements`, `sales_returns`, `payments`, `customer_opening_balance_payments`, `purchases`, `purchase_returns`, `supplier_payments`, `supplier_opening_balance_payments`, `expenses`, `customers`, `suppliers`, `cash_opening_balances` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `bankBalanceAt` | `bank_opening_balances`, `payments`, `opening`, `customer_opening_balance_payments`, `supplier_payments`, `supplier_opening_balance_payments`, `expenses`, `sales_returns`, `purchase_returns`, `movements` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `bankMovementsBetween` | `bank_opening_balances`, `payments`, `sales`, `customers`, `opening`, `customer_opening_balance_payments`, `supplier_payments`, `purchases`, `suppliers`, `supplier_opening_balance_payments`, `expenses`, `sales_returns`, `purchase_returns`, `movements`, `balances` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `periodTransactionsPage` | `payments`, `stock_movements`, `sales_returns`, `sales`, `customers`, `sale_lines`, `supplier_payments`, `purchase_returns`, `purchases`, `suppliers`, `purchase_lines`, `production_consumptions`, `products`, `production_batches`, `sale_return_lines`, `purchase_return_lines`, `customer_opening_balance_payments`, `supplier_opening_balance_payments`, `expenses` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `recentBusinessActivities` | `payments`, `sales`, `customers`, `purchases`, `suppliers`, `customer_opening_balance_payments`, `supplier_payments`, `supplier_opening_balance_payments`, `expenses`, `sales_returns`, `purchase_returns`, `production_batches`, `products`, `stock_movements` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `customerAccountStatement` | `customers`, `customer_opening_balance_payments`, `sales`, `stock_movements`, `payments`, `sales_returns` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierAccountStatement` | `suppliers`, `supplier_opening_balance_payments`, `purchases`, `stock_movements`, `supplier_payments`, `purchase_returns` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `openCustomerOpeningBalances` | `customers`, `customer_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `openSupplierOpeningBalances` | `suppliers`, `supplier_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `findCustomer` | `customers` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `findSupplier` | `suppliers` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `findProduct` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `registerProductBarcode` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `findPurchase` | `purchases` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `findSale` | `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `paymentsForSale` | `payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `allCustomers` | `customers` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `recentlySoldProducts` | `products`, `sale_lines`, `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `activeProducts` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `allProducts` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `openReceivables` | `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `overdueReceivables` | `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `receivablesAging` | `sales`, `customers`, `customer_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `payablesAging` | `supplier_payments`, `purchases`, `suppliers`, `supplier_opening_balance_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `openPayables` | `purchases` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierPaymentsForPurchase` | `supplier_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierPaymentById` | `supplier_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierPaymentByExternalReference` | `supplier_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `allSupplierPaymentsForSupplier` | `supplier_payments`, `purchases` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `supplierPaymentReferenceCount` | `supplier_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `reverseSupplierPayment` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `paymentHistoryForSale` | `payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `allPaymentsForCustomer` | `payments`, `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `saleById` | `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `saleReturnCount` | `sales_returns` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `saleReturnById` | `sales_returns` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `saleReturnLinesById` | `sale_return_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `saleReturnsForSale` | `sales_returns` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `salePaymentCount` | `payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchasePaymentCount` | `supplier_payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchaseLinesForPurchase` | `purchase_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchaseLineById` | `purchase_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `purchaseLineNetAmountCents` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `returnedQuantityForPurchaseLine` | `purchase_return_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `returnedAmountForPurchaseLine` | `purchase_return_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchaseReturnCount` | `purchase_returns` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchaseReturnById` | `purchase_returns` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchaseReturnLinesById` | `purchase_return_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchaseReturnsForPurchase` | `purchase_returns` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `applyReturnToPurchase` | `purchases` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `markSaleCancelled` | `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `markPurchaseCancelled` | `purchases` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchaseCostMovements` | `stock_movements` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `hasLaterStockMovement` | `stock_movements` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `restoreProductCost` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `addStockForReversal` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `subtractStockForReversal` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchaseById` | `purchases` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `salesPage` | `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `salesCount` | `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `salesForReturnSelection` | `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `totalReceivablesCents` | `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `allSuppliers` | `suppliers` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchasesPage` | `purchases` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchasesCount` | `purchases` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `purchasesForReturnSelection` | `purchases` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `updateSalePayment` | `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `updatePurchasePayment` | `purchases` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `dashboardSummary` | `sales`, `stock_movements`, `sales_returns`, `customers`, `customer_opening_balance_payments`, `purchases`, `suppliers`, `supplier_opening_balance_payments`, `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `createSaleWithLines` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `cancelUnpaidSale` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `cancelUnpaidPurchase` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `createPurchaseWithLines` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `createPurchaseReturn` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `createSaleWithInitialPayment` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `createPurchaseWithInitialPayment` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `registerSupplierPayment` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `registerSupplierPayment` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `registerPayment` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `paymentById` | `payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `paymentByExternalReference` | `payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `paymentReferenceCount` | `payments` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `reverseSalePayment` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `saleLinesForSale` | `sale_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `saleLineById` | `sale_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `saleLineNetAmountCents` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `returnedQuantityForSaleLine` | `sale_return_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `totalReturnsForSale` | `sales_returns` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `returnedAmountForSaleLine` | `sale_return_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `addReturnedStock` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `applyReturnToSale` | `sales` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `saleReturnLinesForReturn` | `sale_return_lines` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `createSaleReturn` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Query | `setProductStock` | `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `stockMovementsForProduct` | `stock_movements` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `cancellationMovements` | `stock_movements` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `recentStockMovements` | `stock_movements` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `stockMovementsPage` | `stock_movements` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `stockMovementCount` | `stock_movements` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `inventoryMovementsReport` | `stock_movements`, `products` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `adjustmentOperationCount` | `stock_movements` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Query | `adjustmentMovementsByOperationId` | `stock_movements` | Alcance global; no se detecta tenantId/branchId en SQL. | Exigir tenant autenticado; branchId cuando aplique; joins y relaciones dentro del mismo tenant. |
| Transaction | `adjustStock` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |
| Transaction | `registerProductionBatch` | Ver cuerpo del método | Atomicidad sin autorización ni aislamiento de tenant. | Exigir TenantContext inmutable y BranchContext/CompanyScope autorizado; validar cada registro e idempotency key dentro de la transacción. |

## Reglas obligatorias para la migración

1. La extracción de tablas es sintáctica. Un método transaccional puede llamar otros métodos DAO y tocar más tablas de las que aparecen en su firma.
2. `@Transaction` no sustituye la validación de membresía, permisos, tenant ni sucursal.
3. Los inserts Room sin `@Query` también requieren ownership explícito y validación de claves foráneas.
4. No se debe aceptar `tenantId = NULL` como contexto confiable. Los registros legacy requieren asignación explícita y conciliación.
5. El inventario no se aísla añadiendo `branchId` a `products`: existencias y costos deben residir en balances/ledger por tenant, sucursal y producto.
6. Las claves de idempotencia deben estar acotadas por tenant y tipo de operación.
7. Toda lectura, exportación, paginación y agregado debe usar un scope inmutable; evitar que el contexto cambie entre páginas.

## Conteos extraídos

- Consultas `@Query`: 143
- Métodos `@Transaction`: 31
- Líneas fuente: 3459

## Siguiente revisión

Revisar semánticamente los cuerpos transaccionales y sus callers; después inspeccionar `Entities.kt` para foreign keys, índices únicos y propiedad padre-hijo. Definir pruebas negativas entre tenants/sucursales antes de tocar el schema Room. No se modificó código funcional.
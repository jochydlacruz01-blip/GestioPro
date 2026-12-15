# Enterprise DAO caller coverage and transaction inventory

**Branch:** `enterprise-development`  
**Reviewed baseline:** `ae91d40225e48d29ba3a48d61f69b2862d48b76b`  
**DAO source blob:** `5fbecf6a112c4a97c5d29af19ca30f65612329cb`  
**MainActivity source:** `android/app/src/main/java/com/gestiopro/app/MainActivity.kt`  
**Status:** static source inventory; no runtime isolation changes.

## 1. Reconciled source counts

A fresh scan of the exact DAO blob reports:

- 3,459 lines in `GestionProDao.kt`.
- 143 `@Query` annotations.
- 30 `@Transaction` annotations and 30 corresponding transaction methods.
- 197 suspend DAO function declarations in total.
- 6,787 lines in `MainActivity.kt`.
- 89 distinct DAO method names referenced directly in `MainActivity.kt`.

**Correction to earlier inventory:** prior documents described 31 `@Transaction` annotations. The current source blob contains 30. The earlier figure was an inventory/extraction discrepancy, not evidence of a missing transaction. The 30 annotations were reconciled to these methods below.

The 89 direct MainActivity references are a lexical caller inventory only. It is not a complete call graph: helper methods, tests, generated Room code, indirect calls, and other Kotlin sources must be checked before declaring all DAO callers covered. The 108 DAO suspend declarations not directly referenced by MainActivity must not be labelled dead code; many are transaction-internal primitives, query helpers, or insert/update operations.

## 2. Transaction method inventory

### Product and catalog
- `createProductWithOpeningStock`
- `updateProductDetails`
- `registerProductBarcode`

### Customer and supplier opening balances
- `reverseCustomerOpeningBalancePayment`
- `reverseSupplierOpeningBalancePayment`
- `registerCustomerOpeningBalancePayment`
- `registerSupplierOpeningBalancePayment`
- `updateCustomerWithOpeningBalance`
- `updateSupplierWithOpeningBalance`

### Cash, banking, and expenses
- `recordCashOpeningBalance`
- `recordBankOpeningBalance`
- `recordExpense`
- `voidExpense`

### Period close
- `closePeriod`

### Sales and payments
- `createSaleWithLines`
- `cancelUnpaidSale`
- `createSaleWithInitialPayment`
- `registerPayment`
- `reverseSalePayment`
- `createSaleReturn`

### Purchases and supplier payments
- `createPurchaseWithLines`
- `cancelUnpaidPurchase`
- `createPurchaseReturn`
- `createPurchaseWithInitialPayment`
- `registerSupplierPayment`
- `reverseSupplierPayment`

### Inventory and production
- `adjustStock`
- `registerProductionBatch`

### Transactional read helpers
- `purchaseLineNetAmountCents`
- `saleLineNetAmountCents`

The two line-net amount methods are transactional reads; the other 28 methods perform or coordinate writes. Nested calls inside a Room transaction are not independent authorization boundaries. Their public entry points still need trusted tenant/branch context and their internal helper calls must preserve that scope.

## 3. Scope finding

None of the 30 transaction method signatures currently accepts an authenticated tenant context, authorized branch context, or an equivalent immutable scope object. The reviewed transaction bodies resolve records using ordinary IDs and update the current single-business tables.

This means:
- Atomicity does not imply tenant authorization.
- A valid customer/product/sale ID is not proof that the row belongs to the active company or branch.
- Parent-child validation must be repeated with ownership-aware keys and database constraints.
- All write entry points, including opening balances, reversals, period close, returns, production, and stock adjustments, must be scoped—not just the main sale/purchase functions.

## 4. Caller audit still required

The next audit pass must build a complete call graph for each public DAO use case:

1. Locate every call site in all production Kotlin sources, not only MainActivity.
2. Record the user action/use case that reaches the DAO.
3. Record the IDs and other scope values passed by each caller.
4. Identify callers that bypass the higher-level transaction method and invoke primitive inserts/updates directly.
5. Verify whether operation/idempotency keys survive process death and retry.
6. Record required permission, tenant scope, branch scope, and company-wide exceptions.
7. Add tests for both authorized and unauthorized paths.

Particular attention is required for direct primitive writes such as entity inserts, stock/cost updates, cancellation markers, payment updates, and return application helpers. A caller must not be able to bypass a scoped use case by invoking a lower-level DAO method.

## 5. Implementation rule

Before multi-tenant Enterprise activation, the repository boundary must expose authorized use cases rather than an unrestricted DAO to UI code. Scope must be derived from authenticated membership and server policy; it must never be accepted as a user-editable tenant/branch identifier.

Every scoped read and write must enforce:
- tenant ownership;
- branch ownership where applicable;
- permission for the requested operation;
- ownership of all referenced parent and child records;
- tenant-scoped idempotency;
- atomic ledger, balance, audit, and outbox updates where required.

## 6. Limits

This inventory is static source analysis. It does not prove runtime call behavior, enumerate every indirect call, or validate database isolation. It makes no claim that the Enterprise features are implemented. No Room schema, DAO method, business calculation, UI, backup format, authentication, or synchronization behavior was changed.

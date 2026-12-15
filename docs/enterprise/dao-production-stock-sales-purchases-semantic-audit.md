# Enterprise semantic DAO audit: production, stock, sale, and purchase writes

**Status:** static semantic follow-up on the Enterprise branch source snapshot.  
**Scope:** production batches, manual stock adjustments, sale/purchase creation, initial payments, and visible UI callers.  
**Non-goal:** this is not runtime proof, a complete audit of all call sites, or an implementation of tenant/branch authorization.

## 1. Source snapshot

- `android/app/src/main/java/com/gestiopro/app/data/local/GestionProDao.kt` — blob `5fbecf6a112c4a97c5d29af19ca30f65612329cb`, 3,459 lines.
- `android/app/src/main/java/com/gestiopro/app/MainActivity.kt` — blob `a540196f79c7598d2c2247833c950b2522284fb6`.
- `android/app/src/main/java/com/gestiopro/app/data/local/Entities.kt` — blob `c9cc38b3c5df1c53019b0c717ba8f6a5542cf8d4`.

The reviewed methods are Room transaction methods. Findings below describe source-level controls and gaps; they do not establish runtime correctness under concurrency or process failure.

## 2. Production batch: registerProductionBatch

Observed safeguards:
- Requires nonblank batch ID and operationId.
- A repeated operationId is treated as a no-op only when it resolves to the same batch ID and matching output product, quantity, additional cost, mode, notes, date, compatible computed costs, and grouped ingredient quantities.
- Reusing the operationId with a different batch or ingredient payload is rejected.
- Validates open period, positive output quantity, supported quick/recipe mode, bounded notes, active output and ingredient products, and disallows using the output product as its own ingredient.
- Recipe mode requires ingredients; quick mode forbids recipe consumption rows.
- Ingredient quantities are grouped by product, checked against available stock, and valued using the stored average cost.
- Recipe additional costs are included in batch cost. Output unit cost and weighted average cost are calculated with integer/BigInteger arithmetic and half-up rounding.
- Writes batch, consumption rows, ingredient deductions, finished-goods increment, and stock movement records within the transaction.

Risks and required verification:
- No authenticated tenant or branch context is passed; ingredient/output products and balances are resolved globally in the current local database.
- operationId uniqueness is currently a database-wide constraint, not tenant-scoped.
- The retry comparison groups ingredient quantities, which is useful, but does not establish a branch-specific inventory snapshot or a version precondition.
- Quick-production totalCostCents is trusted as the submitted cost after checking it is positive; validate that the UI/domain source is authorized and that retry semantics preserve the exact accepted cost.
- Add tests for same-product ingredient aggregation, zero/unknown ingredient cost, overflow boundaries, weighted average rounding, insufficient stock, duplicate operation, changed payload, and rollback after each write stage.
- Add concurrent production attempts consuming the same ingredient and verify no negative stock or duplicated batch effects.

## 3. Manual stock adjustment: adjustStock

Observed safeguards:
- Requires a stable nonblank operationId, nonzero delta other than Long.MIN_VALUE, reason, and timestamp.
- A repeated operationId is a no-op only when exactly one existing adjustment movement matches product, direction, quantity, reason, and timestamp; a changed payload is rejected.
- Requires an open period, existing active product, and nonnegative resulting stock.
- Updates product stock and inserts an adjustment movement in one transaction.

Risks and required verification:
- The operation ID is globally unique by lookup semantics and is not scoped by tenant/branch.
- The product balance and movement are global; Enterprise must bind the adjustment to an authorized branch balance and append-only branch ledger.
- Validate operationId reuse across different tenant/branch contexts after scoping is introduced.
- Test concurrent opposing adjustments, overflow, retries after uncertain commit, and rollback if movement insertion fails.
- Caller supplies LocalDateTime.now() when saving; verify editor-generated operationId is stable across process recreation and retries.

## 4. Sale creation and inventory deduction: createSaleWithLines

Observed safeguards:
- Requires an open period and validates total = subtotal - discount + delivery, nonnegative amounts, zero initial paid amount, matching balance, and open status.
- Validates an optional customer exists and is active.
- Resolves each product, captures current cost snapshots, validates sale line ownership/quantities/prices/totals, and verifies subtotal matches detail.
- Aggregates requested quantities per product, checks active status and sufficient stock, then uses a conditional stock decrement.
- Inserts sale header, sale lines, and stock movement rows inside one transaction.
- Wraps failures with a stage-specific SaleSaveException while preserving coroutine cancellation.

Risks and required verification:
- No tenant/branch authorization context is provided for customer, product, sale, or stock movement.
- A stock decrement condition protects against a stale/insufficient balance, but the balance itself is global rather than branch-scoped.
- Cost snapshots and sale totals need explicit aggregate versioning and server validation in Enterprise.
- Test duplicate product lines, concurrent sales against the last available units, rollback after stock decrement, and retry after commit/response loss.

## 5. Purchase creation and inventory/cost update: createPurchaseWithLines

Observed safeguards:
- Requires an open period, valid discount arithmetic, zero initial paid amount, correct balance/status, and an active optional supplier.
- Requires nonempty detail with matching purchase ID, positive quantities, nonnegative costs, and exact line arithmetic/subtotal.
- Groups quantities and lines by product, calculates discounted purchase value per product, and updates stock and weighted average cost.
- Treats zero existing cost as unknown rather than free inventory when establishing a first usable cost.
- Uses conditional updates for active products and writes purchase, lines, and stock movements in the same transaction.

Risks and required verification:
- No tenant/branch context; purchase and inventory receipt cannot yet be assigned to an authorized receiving branch.
- Weighted-average calculation needs deterministic fixtures for partial quantities, discounts, zero-cost legacy stock, and large values.
- Test concurrent receipts and sales for the same product, rollback after cost update, and exact reconciliation between purchase lines and movement values.
- Enterprise must decide how landed costs and branch-specific freight are allocated before implementing branch inventory valuation.

## 6. Initial sale/purchase payment wrappers

`createSaleWithInitialPayment` calls `createSaleWithLines` and then `registerPayment` inside the wrapper transaction. `createPurchaseWithInitialPayment` similarly calls `createPurchaseWithLines` and `registerSupplierPayment`. This composes creation, stock effects, initial payment, and aggregate balance updates atomically at the Room transaction level.

Important idempotency gap:
- These wrapper calls do not pass an externalReference/operation key to the nested initial payment registration.
- The UI caller supplies a stable transaction ID as the sale or purchase ID, but the payment ledger row itself is created with no externalReference.
- A fully committed transaction followed by a lost response may therefore not be recognized by the payment-level idempotency check. Retrying the wrapper may fail on duplicate sale/purchase insertion instead of returning a validated no-op result.
- Do not fix this by silently generating a new payment key on each attempt. The target design must derive a deterministic initial-payment operation key from the parent transaction ID and payment purpose, or persist an explicit operation ID, then compare the full payload on retry.
- Before changing code, add tests proving retry behavior for zero and nonzero initial payments, exact payload replay, and same parent ID with altered payment payload.

Other required checks:
- Verify that initial payment method normalization matches the accepted method set.
- Ensure a zero initial payment does not create a payment ledger row.
- Reconcile initial payment, cash/bank movement, receivable/payable balance, and period report totals.
- Keep sale delivery charge outside inventory cost and verify it appears exactly once in sale total and cash/receivable calculations.

## 7. Period closing: closePeriod

Observed behavior:
- Validates month format and requires the month to be in the past.
- Requires no existing closing for that month, validates closing date, calculates period report and profit, and stores a snapshot including cash-only net cash flow.
- The source comments explicitly distinguish physical cash from transfers and other payment methods.

Enterprise scope gap:
- The month uniqueness and period report queries are global in the current model; a single close can aggregate all local records and the month cannot be independently closed per tenant/branch.
- The closing API accepts month/date only; it does not require tenant scope, branch scope, actor, approval, or an immutable report snapshot version.
- Target design must define company-wide vs branch close, consolidation rules, approval/reopen controls, and per-scope uniqueness before migration.

## 8. Cross-cutting severity

### P0 — tenant and branch ownership

All reviewed operations use simple IDs and global product stock/cost. None accepts an authenticated tenant context or authorized branch context. These methods are not safe as multi-tenant/multi-branch Enterprise operations.

### P0 — branch inventory

Sales, purchases, production, returns, and adjustments mutate ProductEntity stock/cost directly. The future model must route all such effects through tenant + branch + product balances and an append-only movement ledger. Adding branchId only to transaction headers would not be sufficient.

### P1 — initial-payment retry identity

The initial-payment wrappers do not assign a stable externalReference to their nested payment row. This is a concrete retry-contract gap to address with deterministic operation identity and regression tests before enabling offline retries.

### P1 — period-close scope

Monthly closing is global in the present model and must become explicitly tenant/branch scoped or have a documented company-wide consolidation context.

### P1 — concurrency and reconciliation evidence

Static inspection does not prove concurrent stock safety across all workflows, crash recovery, or reconciliation of cash/bank and inventory reports. Instrumented tests must exercise concurrent sales, purchases, production, adjustments, returns, and closing.

## 9. Required tests before implementation sign-off

1. Production duplicate operation with identical payload is a no-op; changed payload is rejected.
2. Production consumption cannot exceed the authorized branch's ingredient balance.
3. Weighted average cost remains exact across recipe/quick production and partial inventory.
4. Stock adjustment retries are idempotent and reject changed payload.
5. Concurrent adjustments and sales cannot create negative stock.
6. Sale and purchase creation roll back header, lines, stock, costs, and movements together.
7. Initial sale payment uses a deterministic key and exact retry returns the original outcome.
8. Initial supplier payment uses a deterministic key and exact retry returns the original outcome.
9. Same parent transaction ID with changed initial payment amount/method is rejected.
10. Period closing is isolated by the approved tenant/branch/company scope.
11. Cross-tenant and cross-branch product/customer/supplier references are rejected.
12. Cash, bank, inventory, receivable/payable, and period-close reports reconcile after every operation.

## 10. Conclusion and boundary

The current DAO has meaningful transaction boundaries, conditional stock updates, arithmetic checks, and operation-key safeguards in selected workflows. It still represents a single local business, not an Enterprise tenant/branch system. The initial-payment wrappers have a concrete idempotency gap requiring regression coverage. No code, Room schema, migration, UI behavior, or calculation was changed by this audit.

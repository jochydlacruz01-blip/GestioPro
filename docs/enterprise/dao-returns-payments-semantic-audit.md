# Enterprise semantic DAO transaction audit: returns and payment paths

**Status:** static semantic follow-up; findings are based on the Enterprise branch source at the recorded baseline.  
**Scope:** sale returns, purchase returns, customer collections, supplier payments, and their visible MainActivity call paths.  
**Non-goal:** this is not a runtime test, exhaustive caller audit, or authorization implementation.

## 1. Source inspected

- android/app/src/main/java/com/gestiopro/app/data/local/GestionProDao.kt
- android/app/src/main/java/com/gestiopro/app/MainActivity.kt
- android/app/src/main/java/com/gestiopro/app/data/local/Entities.kt

The DAO file inspected was blob 5fbecf6a112c4a97c5d29af19ca30f65612329cb (3,459 lines). The MainActivity file inspected was blob a540196f79c7598d2c2247833c950b2522284fb6. The inspection is static and tied to those exact source snapshots.

## 2. Sale return transaction: createSaleReturn

Observed safeguards:
- The transaction recognizes an exact retry by return ID, comparing the stored header and normalized/sorted detail rows; a same-ID request with different data is rejected.
- It requires an open accounting period, positive amount, non-empty lines, supported settlement/payment method, and non-blank reason.
- It loads the parent sale and rejects cancelled sales.
- It rejects duplicate sale-line references and verifies each referenced sale line belongs to the selected sale and product.
- It checks positive quantity/amount, non-negative historical cost, supported stock condition, exact header/detail amount equality, and cumulative returned quantity.
- It caps cumulative returned line value using the discounted net line amount and proportional quantity.
- It restocks only lines marked restock, aggregates by product before updating stock/cost, and writes stock movement records.
- It applies credit/refund limits against the current sale balance/paid amount and updates sale totals and balances in the same Room transaction.

Risks and required verification:
- The operation has no authenticated tenant or authorized branch context; its IDs resolve in the current unscoped local database.
- Stock and weighted average cost are still global product fields, not branch-owned balances.
- Validate rounding boundaries for multiple partial returns of one line and multiple lines for the same product.
- Add concurrent duplicate-return tests and rollback tests that interrupt between stock, ledger, and parent aggregate writes.
- Verify financial reporting treatment of refunds versus credit settlements, including cash movement and period-close aggregation.

## 3. Purchase return transaction: createPurchaseReturn

Observed safeguards:
- Exact retry is recognized by return ID and normalized/sorted detail equality.
- It requires an open period, positive amount, supported settlement/payment method, non-empty lines, and a reason.
- It rejects returns against cancelled purchases.
- It validates unique purchase-line references and confirms each original line belongs to the selected purchase and product.
- It enforces cumulative returned quantity and proportional net-line amount ceilings after purchase discount.
- It aggregates stock deductions by product and checks available stock before applying the deduction.
- Credit settlement is capped by the outstanding balance; refund settlement is capped by the amount already paid.
- It writes return header/details, stock movements, and purchase aggregate changes within one transaction.

Risks and required verification:
- No authenticated tenant/branch context is passed or resolved by these methods.
- Stock/cost are global product values; a return cannot yet be constrained to the branch that received the purchase.
- Test multiple partial returns after discounts, stock changes between purchase and return, rounding boundaries, and concurrent attempts.
- Verify the purchase return's effect on supplier payable, cash/bank refunds, and accounting reports for both settlement modes.
- Confirm operational policy for a refund when a purchase has prior payment reversals or other supplier adjustments.

## 4. Customer collection: registerPayment and reverseSalePayment

Observed safeguards:
- Positive payment amounts are validated through the shared payment calculation and cannot exceed the remaining sale balance.
- Cancelled sales are rejected.
- When an external reference is supplied, an existing reference is accepted only if sale, amount, date, note, and method match; a reference reused for a different payload is rejected.
- A payment whose reversal reference already exists cannot be accepted as a fresh retry.
- Payment row insertion and sale paid/balance/status update occur inside the Room transaction.
- Reversal appends a negative compensating payment row rather than deleting the original, validates the original positive row, rejects cancelled sales, validates date order and available paid balance, and prevents a repeated reversal reference.

Caller observations:
- MainActivity supplies an operationKey as externalReference from PaymentEditor.
- If the DAO call throws after a possible commit, the caller checks payment history for that operationKey before deciding whether to report the failure. This is a useful recovery pattern, but must be covered by interruption tests.
- The caller does not pass tenant, branch, actor, or membership context.

Risks and required verification:
- Idempotency is conditional on a nonblank external reference. All production entry points must always supply a stable operation key for retryable payment writes.
- Confirm operationKey lifetime and persistence across activity/process recreation; a newly generated key after an uncertain timeout would not deduplicate the original operation.
- A return refund and a payment reversal are different business events; verify the permitted combinations so the same economic amount cannot be refunded twice through separate workflows.
- Test simultaneous payments against the same sale, repeated upload/retry, reversal after partial payments, and close-period boundaries.
- The server-side Enterprise implementation must scope idempotency by tenant/producer and verify payload digest.

## 5. Supplier payment: registerSupplierPayment and reverseSupplierPayment

Observed safeguards:
- The method validates payment method and positive amount, rejects missing/cancelled purchases, and applies the shared overpayment validation.
- With an external reference, it compares purchase, amount, date, note, and method; conflicting reuse is rejected.
- It prevents a payment already reversed from being treated as a fresh retry.
- Supplier payment insertion and purchase paid/balance/status update are transactional.
- Reversal appends a negative supplier-payment row, verifies original payment and purchase, enforces date order and remaining paid amount, and uses a reversal reference to prevent duplicate reversal.

Caller observations:
- MainActivity passes the PaymentEditor operationKey as externalReference.
- On an exception, it checks supplier payment history for that key to distinguish a committed write from a failed write.
- No tenant/branch/actor/membership context is supplied.

Risks and required verification:
- Idempotency depends on callers always supplying a stable nonblank operation key.
- Verify operationKey persistence across process death and network/DB interruption.
- Test concurrent supplier payments, reversal after subsequent payments, purchase cancellation interactions, and period-close boundaries.
- Reconcile supplier refund and credit return semantics with supplier payment reversals so the same value cannot be adjusted twice.

## 6. Cross-cutting findings

### P0 — scope and authorization

The inspected transaction APIs operate on simple IDs and do not receive an authenticated tenant context or authorized branch context. This is incompatible with multi-tenant Enterprise isolation. A local database transaction is not an authorization boundary.

### P0 — inventory ownership

Return transactions update ProductEntity stock/cost and global stock movements. Enterprise must move balances to tenant + branch + product scope and preserve append-only movements before enabling multi-branch operations.

### P1 — retry contract is caller-dependent

Payment writes use externalReference-based idempotency, and MainActivity currently supplies operationKey. The contract must guarantee stable key reuse across uncertain outcomes and process restarts. Return writes use a caller-provided return ID and deterministic line IDs; verify the editors preserve the same operation ID after a timeout.

### P1 — financial semantics need end-to-end tests

DAO arithmetic and atomic updates do not alone prove cash/bank, supplier/customer ledger, refund, return, and report reconciliation. Tests must cover both settlement types and all downstream aggregates.

### P1 — concurrency and migration evidence

Static source review does not prove SQLite contention behavior, Room transaction rollback under process interruption, or legacy migration correctness. Add deterministic instrumented tests with two independent operations and a two-tenant/two-branch fixture after the target schema is approved.

## 7. Required tests before implementation sign-off

1. Exact duplicate sale return is accepted as no-op; changed payload with same ID is rejected.
2. Exact duplicate purchase return is accepted as no-op; changed payload with same ID is rejected.
3. Partial returns cannot exceed original line quantity or discounted net value after repeated operations.
4. Restock and damaged return conditions produce the correct stock/cost behavior.
5. Purchase return cannot deduct more stock than the authorized branch balance.
6. Same payment operation key and same payload applies once; same key with changed payload is rejected.
7. A payment key survives simulated process death and is reused after an uncertain commit.
8. Concurrent customer/supplier payments cannot overpay the same aggregate.
9. Payment reversal and return refund cannot double-adjust the same economic obligation.
10. Every operation is rejected when tenant/branch ownership does not match the authenticated context.
11. Every multi-row operation rolls back completely when a later write fails.
12. Report, cash/bank, customer/supplier balance, and inventory ledgers reconcile after each operation.

## 8. Conclusion and boundary

The inspected paths contain meaningful local transaction, validation, and retry safeguards. This is not evidence of Enterprise readiness: tenant/branch authorization, branch-owned stock, server idempotency, and runtime concurrency/recovery tests are still absent. No code, Room schema, migration, calculation, or UI behavior was changed by this audit.

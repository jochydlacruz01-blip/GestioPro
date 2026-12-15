# Enterprise DAO transaction semantics audit — first pass

**Branch:** `enterprise-development`  
**Source:** `android/app/src/main/java/com/gestiopro/app/data/local/GestionProDao.kt`  
**Source blob:** `5fbecf6a112c4a97c5d29af19ca30f65612329cb`  
**Source size:** 3,459 lines  
**Scope:** Static review of the DAO's `@Transaction` methods and selected write paths. This is not a runtime test or a complete review of all 143 SQL queries.

## Executive assessment

The current DAO has meaningful local-database safeguards: multi-row business operations are grouped in Room transactions, many operations validate business periods and monetary/quantity invariants, and several write paths recognize exact retries or reject reuse of an idempotency reference with changed input.

Those protections are local-business safeguards, not Enterprise isolation. The inspected transaction APIs accept business row IDs and payloads but do not accept an authenticated tenant context or authorized branch context. They cannot enforce that a caller is authorized for the business or branch represented by the rows. Adding ownership columns without redesigning these APIs and their SQL would leave a large class of cross-tenant/cross-branch risks.

## Transaction inventory and observed patterns

The DAO contains 31 `@Transaction` annotations. The inventory includes write operations and a small number of transaction-wrapped read/amount helpers; annotation count must not be interpreted as 31 independent multi-row writes.

Reviewed write families include:

- Product creation with opening stock and optional barcode aliases.
- Customer and supplier opening-balance payment registration and reversal.
- Cash and bank opening-balance registration.
- Customer/supplier opening-balance edits.
- Product detail updates and barcode registration.
- Period close, expense registration and expense voiding.
- Sale creation, sale cancellation, sale return, initial-payment sale creation, payment registration and payment reversal.
- Purchase creation, purchase cancellation, purchase return, initial-payment purchase creation, supplier payment registration and supplier-payment reversal.
- Stock adjustment and production batch registration.

## Positive controls observed

1. **Atomic multi-row operations:** sale creation updates inventory, inserts the sale header and lines, and writes stock movements inside one transaction. Purchase and production paths likewise coordinate parent records, detail rows, inventory/cost updates and ledger movements.
2. **Sale input validation:** validates non-empty lines, line ownership by sale ID, positive quantities, non-negative values, exact line arithmetic, subtotal equality, discount bounds, delivery bounds and total consistency.
3. **Stock protection:** sale and production paths check active products and available quantities; stock changes use conditional updates and verify affected-row counts.
4. **Exact-retry behavior:** several operations compare an existing record and its details before treating a repeated request as a no-op. Reusing a reference with changed input is rejected.
5. **Payment reversal safeguards:** payment reversals validate the original record, prevent reversal-of-reversal, check chronology and current balances, and create a negative ledger entry while updating the parent balance.
6. **Return safeguards:** sale-return logic validates original sale-line membership, cumulative returned quantities, proportional discounted amount limits, historical cost snapshots, settlement rules and inventory restocking.
7. **Period controls:** many financial write operations call `requireOpenPeriod`; period close computes totals and stores a snapshot in one transaction.
8. **Cancellation history:** unpaid sale/purchase cancellation checks payments/returns and writes compensating stock movements instead of deleting history.

## Enterprise-critical gaps

### P0 — No authenticated ownership context

None of the reviewed transaction method signatures takes an authenticated tenant context or an authorized branch context. Methods resolve rows by IDs such as `saleId`, `purchaseId`, `productId`, or `customerId`. This is acceptable only under the current single-business local assumption. In Enterprise, the service/repository boundary must obtain a trusted context and every read, validation, insert, update and aggregate must be scoped to it.

A client-supplied `tenantId` or `branchId` alone is not authorization. The backend must validate identity, active membership, role/permission and branch assignment before issuing an operation.

### P0 — Inventory writes assume one global product balance

Sale, purchase, adjustment, cancellation, return and production transactions read or mutate `ProductEntity.stockMilliUnits` and `ProductEntity.costCents`. This cannot represent independent stock or weighted-average cost per branch. Enterprise must route all stock mutations through a tenant+branch+product inventory balance and append-only movement ledger; the same transaction must validate the authorized branch.

### P0 — Parent-child checks are incomplete as database constraints

Some transaction bodies perform useful application-level checks, but the current schema still lacks ownership-aware composite foreign keys. A child record can only be proven to belong to a tenant/branch when both the transaction and database constraints enforce that relationship. The sale-return path manually checks original line membership; the entity audit also identified that `sale_return_lines.saleLineId` has no declared FK. These must be reconciled in the target schema, not left to UI validation.

### P1 — Idempotency keys are not yet a tenant/branch contract

Current idempotency mechanisms include external references, operation IDs, reversal references, record IDs and movement source IDs. Several are globally unique within their table or use global lookups. Enterprise must define key scope explicitly (usually tenant + operation namespace, and branch where the operation is branch-local), bind each key to a canonical request hash/payload, and reject reuse across tenants or branches. A key must not become a way to probe another tenant's operation.

### P1 — Period close and financial snapshots are globally keyed

`period_closings.month` is unique globally in the present local database, and `closePeriod` aggregates unscoped DAO reports. Enterprise closing identity must include the correct company/branch scope and currency/accounting policy. A branch close and a company-wide consolidation must be distinct, explicit operations.

### P1 — Several operations require race-condition and retry testing

The inspected methods contain affected-row checks and transaction boundaries, but static reading cannot establish behavior under concurrent requests, process death, sync replay or multiple devices. Tests must exercise duplicate requests, same idempotency key with changed payload, competing stock consumption, concurrent payment/reversal, simultaneous return, and cancellation racing with payment/return.

## Required target transaction contract

Every Enterprise write operation should follow this sequence:

1. Receive an authenticated actor context created by the trusted identity layer.
2. Resolve and authorize the tenant membership and requested branch/scope on the server.
3. Start one database transaction with the validated immutable scope.
4. Load all parent/master rows using tenant and branch predicates; reject missing, archived, foreign-scope or unauthorized rows without leaking their existence.
5. Validate business invariants, open-period policy, permission and idempotency key within that same transaction.
6. Mutate scoped balances and append ledger/audit/outbox records atomically.
7. Commit only if all rows share the same ownership scope; otherwise roll back.
8. Return a result that does not expose another tenant's identifiers or aggregate data.

## Required test matrix before schema activation

- Same sale/payment/product IDs queried under a different tenant context.
- Child insert referencing a parent in another tenant.
- Sale/purchase line referencing a product from another tenant.
- Return line referencing a sale line from another sale, tenant or branch.
- Concurrent stock depletion from two devices in one branch and across two branches.
- Same idempotency key repeated identically, repeated with altered payload, and replayed under another tenant/branch.
- Concurrent payment and reversal; duplicate reversal; replay after timeout.
- Sale/purchase cancellation racing with payment or return.
- Period close for two branches in the same month and company-wide consolidation.
- Process interruption between business record, ledger, audit and outbox writes.
- Restore and offline sync replay under the wrong tenant or branch.

## Limits and next audit steps

This is a static first pass over transaction bodies and selected related queries. It does not prove generated SQL behavior, database isolation under concurrency, caller authorization, backend behavior, migration safety, or test execution. No functional code, Room schema, DAO query, calculation, or Emprendedores branch was changed.

Next, inspect all transaction bodies and their helper/caller paths by domain, then map every write query to ownership scope and transaction boundary. In particular, finish the purchase-return/payment/cancellation paths and inspect the callers that choose business dates, IDs and operation references before designing the Enterprise repository/service API.

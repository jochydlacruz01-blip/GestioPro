# Enterprise inventory by branch and inter-branch transfers

**Branch:** `enterprise-development`  
**Baseline:** `dcc7087d808a24527f14c98d8b40635f10df59eb`  
**Status:** target data model and invariants; no inventory code or calculations changed.

## 1. Current-state finding

The current `ProductEntity` stores `stockMilliUnits` and `costCents` directly on the product row. That is a single global stock/cost balance. `StockMovementEntity` references a product, but has no tenant or branch identity. Production consumption and production batches also refer to the global product inventory. This model cannot safely represent independent branch balances.

The Enterprise design must separate the company catalog from branch inventory. Adding a `branchId` column to the existing product table would be insufficient and could corrupt the meaning of existing stock and cost.

## 2. Target model

### Company catalog
`Product` remains tenant-owned and contains shared catalog attributes:
- tenant ID, product ID, SKU, name, description, barcode aliases, active state.
- Default selling price and catalog metadata, subject to an explicit company policy.
- No authoritative branch stock quantity.

### Branch inventory balance
A separate balance row is keyed by:
- `tenantId`
- `branchId`
- `productId`

It stores on-hand quantity, reserved quantity if reservation is introduced, available quantity, cost basis/value, version, and updated timestamp. The composite key and foreign-key constraints must ensure that the branch and product belong to the same tenant.

### Inventory movement ledger
Each movement records:
- tenant, branch, product, movement ID and idempotency key.
- movement type and direction.
- quantity in milli-units.
- before/after balance or a ledger-derived balance reference.
- unit cost and extended cost snapshots where relevant.
- source document/type/ID, actor, timestamp, reason and reversal reference.

Movement rows are append-only for normal users. Corrections are compensating movements, not silent edits or deletes.

### Production
Production batch and consumption records belong to one tenant and one originating branch. Every input consumption and output receipt updates that branch's inventory in one atomic transaction. A production batch cannot consume stock from another branch implicitly.

## 3. Inter-branch transfer aggregate

A transfer is a first-class aggregate, not two unrelated stock adjustments.

Suggested transfer header:
- transfer ID, tenant ID, source branch ID, destination branch ID.
- status, created by, approved by, shipped by, received by.
- created, approved, dispatched, received and cancelled timestamps.
- reference, notes and idempotency key.

Suggested transfer lines:
- product ID, requested quantity, dispatched quantity, received quantity.
- cost snapshot and valuation metadata.
- optional discrepancy reason and resolution reference.

### Lifecycle
1. **Draft** — editable request; no stock effect.
2. **Approved** — authorization and source availability validated; no stock effect unless reservation policy is enabled.
3. **In transit** — source branch is debited and a transfer-in-transit balance/ledger is credited atomically.
4. **Partially received** — destination records actual received quantities; discrepancies remain explicit and unresolved.
5. **Received** — all quantities reconciled; transfer is closed.
6. **Cancelled** — allowed only before dispatch, with reservation release if applicable.
7. **Discrepancy resolution** — a separately authorized adjustment/recovery workflow; never rewrite dispatched quantities.

For each line, dispatch must not exceed approved quantity or available source stock. Receiving must not exceed dispatched quantity. A repeated dispatch/receive request with the same idempotency key must not double-post.

## 4. Costing policy

The current product-level `costCents` is not a sufficient branch cost model. Enterprise must choose and consistently apply one valuation policy before inventory implementation.

Recommended initial policy: **weighted-average cost per tenant + branch + product**. It is operationally understandable and supports branch-specific receipts and production, but it requires precise rules for negative stock, returns, transfers, and rounding.

- Purchase receipt updates the destination branch average cost using the received quantity and landed cost.
- Sale consumes the branch's current average cost and stores an immutable cost snapshot on sale lines.
- Production consumes inputs at the originating branch's current average costs and values outputs using the documented production-cost allocation.
- Transfer dispatch carries a source valuation snapshot; receipt uses that transferred valuation as incoming cost, with freight/transfer costs handled through an explicit allocation rule.
- Customer returns restore cost from the original sale-line snapshot where appropriate, not the current product cost.
- Supplier returns reverse the relevant receipt valuation using the original receipt/movement snapshot.
- Historical sale and purchase snapshots are never recalculated by a later cost-policy change.

Negative stock should be blocked by default. If the business later requires negative stock, it needs a separately approved policy and deterministic provisional-cost treatment.

## 5. Required invariants

- Every inventory row resolves to exactly one tenant and one branch.
- Product, branch, source document, and movement must all belong to the same tenant.
- No branch may spend, sell, consume, or transfer another branch's available stock.
- A transfer has one source and one destination within the same tenant; they must differ.
- Every stock-changing business operation writes its business document, movement ledger, and balance update atomically.
- Balance changes use optimistic version checks or equivalent serialization to prevent concurrent overselling.
- Idempotency is enforced server-side and in the local outbox.
- Reversals are compensating records with actor, reason and original reference.
- Company-wide reports aggregate branch ledgers only with explicit permission.
- Branch deletion is prohibited while referenced operational history exists; deactivate instead.

## 6. Required tests

- Two branches start with independent balances for the same product.
- A sale in branch A does not alter branch B stock.
- Production in branch A cannot consume branch B stock.
- Transfer dispatch debits only the source and creates in-transit value.
- Partial receipt credits only the received quantity.
- Over-receipt, over-dispatch, self-transfer and cross-tenant transfer are rejected.
- Duplicate dispatch/receipt requests are idempotent.
- Concurrent sales cannot drive stock below zero.
- Purchase, sale, return, production and transfer preserve weighted-average valuation.
- Branch reports reconcile opening balance + movements = closing balance.
- Migration preserves legacy quantities, costs and movement history exactly.

## 7. Decisions required before schema implementation

- Confirm weighted-average costing or select another valuation method.
- Decide whether transfers require approval and whether approval reserves stock.
- Define treatment of freight, taxes and other landed costs.
- Define permissions for receiving discrepancies and stock adjustments.
- Decide whether catalog price is company-wide or branch-overridable.
- Define offline transfer behavior; dispatch/receipt should require server coordination unless a robust signed offline protocol is specified.

No Room entities, DAO queries, stock calculations, production behavior, or Emprendedores code were changed by this design.

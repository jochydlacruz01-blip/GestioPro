# Enterprise reporting, aging, dashboard and export scope audit

## Scope and method

Static review of report-related queries in `GestionProDao.kt` and visible report/export call paths in `MainActivity.kt` on `enterprise-development`. Reviewed monthly sales/purchase/expense totals, period profit, period summary, transaction detail paging, inventory movement reports, receivable/payable aging, dashboard summary, recent activities, and bank balance/statement calculations.

This is a source-level audit. It is not a runtime reconciliation, a complete review of every UI caller, or proof about external services.

## Existing behavior and safeguards to preserve

- Period transaction detail is assembled from sales, purchases, production, cancellations, returns, collections, supplier payments, opening-balance payments, expenses and expense voids.
- Period detail uses a stable ordering by `occurredAt`, `operationType` and `referenceId`, and accepts a bounded limit/offset.
- The monthly sales and purchase aggregates account for returns and cancellation movements; expense totals account for voids in the voiding month.
- Receivable and payable aging include opening balances as separate rows and account for negative compensating payment entries.
- Inventory movement export joins the movement ledger to the current product catalog and supports a date range and optional product filter.
- Period cash flow explicitly classifies cash separately from transfers; bank balance calculation uses transfer-only movements.
- The visible CSV export path re-reads the summary and detail from the DAO and writes detail in pages instead of loading the entire transaction history into memory.

## Findings and Enterprise requirements

### P0 — reporting and dashboard queries have no tenant or branch scope

The reviewed query signatures accept dates, product IDs, pagination values or a local date, but no authenticated tenant context or authorized branch context. This includes monthly totals, `periodReport`, `periodProfit`, `periodTransactionsPage`, aging, `dashboardSummary`, `recentBusinessActivities`, inventory movement reports, bank balance and bank statement queries.

As a result, these queries are only safe in the current single-business local database. Reusing them in a shared multi-tenant or multi-branch store would allow cross-scope aggregation or disclosure.

**Required target:** every report request must carry a server-authenticated tenant scope and an explicitly authorized company-wide or branch scope. Scope must be applied to every source table and every subquery/union branch, not just the outermost query. Report builders must not accept an arbitrary tenant ID as proof of authorization.

### P0 — aging reports do not share one consistent as-of-date contract

`payablesAging(today)` sums supplier payments only through the end of the requested day for both purchase and opening-balance rows. In contrast, invoice rows in `receivablesAging(today)` use the denormalized current `sales.paidCents` and `sales.balanceCents`, while opening-balance rows calculate payments through the requested day.

This is adequate for the visible current-day call pattern, but the method signature suggests an as-of date. If it is used for a historical date, invoice receivables can reflect payments recorded after that date while opening receivables do not.

**Required target:** define aging as either strictly current-state (remove misleading historical-date semantics) or fully as-of-date. For historical aging, calculate invoice paid/balance from dated payment and credit-return ledgers through the cutoff, consistently for receivables and payables. Include reversal rows and cancellation/return rules.

### P1 — CSV summary and detail are not read from one database snapshot

The visible export path first fetches `periodReport` and `periodProfit`, then fetches `periodTransactionsPage` repeatedly with separate DAO calls. There is no transaction/snapshot held across the entire export. If a sale, payment, return, expense, or void is recorded while pages are being written, the summary and detail can represent different database states. Offset pagination can also skip or repeat rows if new rows are inserted ahead of the current offset during export.

**Required target:** create an immutable report snapshot or use a database read transaction that covers the complete export. Prefer keyset pagination over mutable offset pagination for large exports, with a stable composite cursor such as occurredAt + operationType + referenceId. Bind the currency code, date range, tenant, branch/company scope, actor and generation timestamp into the export request/manifest.

### P1 — financial report arithmetic needs an approved delivery policy

Sale creation defines total as subtotal minus discount plus delivery. Monthly sales totals and transaction detail include delivery in the sale amount. The reviewed `periodProfit` gross-profit formula uses subtotal minus discount and product cost, without adding delivery.

This may be intentional if delivery is treated as a pass-through/non-margin charge, but it is not explicit in the reviewed report contract. It must not be silently changed during tenantization.

**Required target:** decide whether delivery is revenue, a separate recovery account, or a pass-through cost. Represent delivery income and delivery expense distinctly if needed. Add test cases proving sale total, monthly sales, period report, gross profit and cash/bank movement reconcile under the approved policy.

### P1 — report rows mix event and aggregate semantics

Period transaction detail contains both original business records and separate reversal/cancellation events. For example, an original sale can appear in its creation period and a negative cancellation row can appear in the later cancellation period. Expense voids likewise appear as a negative event at the void date. This is a sound event-history pattern, but consumers must distinguish transaction volume from net financial effect and must not sum all displayed rows as if they were all cash movements.

**Required target:** publish explicit column semantics: gross transaction amount, cash impact, receivable/payable impact, inventory impact, and status. Do not derive one from another. Keep reversal/cancellation rows immutable and link them to their originating operation.

### P1 — inventory report labels use current product master data

`inventoryMovementsReport` joins historical stock movements to the current `products` row for name and SKU. If a product is renamed or its SKU changes, an old movement report displays the current name/SKU rather than the value at the time of movement.

**Required target:** decide whether historical reports should show current catalog labels or historical snapshots. For audit-grade exports, capture product display name and SKU (or a stable catalog version reference) in the movement/event at write time. Retain product ID as the permanent identity.

### P1 — dashboard and recent activity are global convenience queries

`dashboardSummary(localDate)` aggregates company-wide sales, receivables, payables and counts. `recentBusinessActivities(limit)` merges many operational tables without a date or scope parameter. They are convenient for one local business but cannot become Enterprise home-screen sources without authorization-aware scoping and explicit aggregation permissions.

**Required target:** define separate branch dashboard and consolidated company dashboard contracts. Company-wide aggregates require explicit permission and should expose which branches are included. Recent activity must be scoped before applying its limit; applying a limit to a global union and filtering afterward can hide authorized branch events behind other branches' newer events.

### P1 — financial report currency is captured from mutable global profile

The visible export call passes `BusinessCurrency.code` to the CSV builder at export time. Current currency is stored in the single-business profile. Enterprise needs currency to be a property of the tenant/accounting context, and any report must retain the currency snapshot used when generated.

**Required target:** capture currency and precision policy in an immutable report request. If a tenant supports multiple currencies, never sum unlike currencies without an explicit conversion policy, exchange-rate source, effective timestamp and retained conversion snapshot.

## Required verification matrix

1. Tenant A cannot read any dashboard, aging, report, recent activity, bank statement or inventory export belonging to tenant B.
2. Branch A report excludes Branch B by default; authorized company-wide report reconciles exactly to the sum of included branches.
3. All `UNION ALL` arms and nested subqueries enforce identical scope.
4. Receivable and payable aging produce consistent as-of-date balances with backdated payments, future-dated payments, reversals, returns and cancellations.
5. Export summary and all detail pages are from one immutable snapshot despite concurrent writes.
6. Pagination has no duplicate or missing rows when new events arrive; cursor ties are deterministic.
7. Sale delivery treatment reconciles across sale total, period sales, gross profit, cash and bank.
8. Original and reversal events net correctly without double-counting cash, debt, refunds or inventory.
9. Historical inventory reports follow the approved historical-label policy after product rename/SKU change.
10. Currency changes cannot alter an already generated report; mixed-currency aggregation is rejected unless a conversion snapshot is supplied.
11. Report output is permission-checked separately from on-screen read access, and exported files include scope and generation metadata.
12. Query plans and indexes are tested with realistic multi-tenant and multi-branch volumes; scope predicates must not create unbounded full-table scans.

## Decisions required before implementation

- Branch-only versus company-wide default for each dashboard and report.
- Whether historical aging is required or only current aging.
- Delivery accounting policy for revenue, pass-through and costs.
- Historical product label snapshot policy.
- Currency model: one currency per tenant or multiple currencies with explicit conversion.
- Export snapshot storage/retention and audit-event policy.
- Which roles can view, aggregate, print and export each report.

## Explicit non-changes

This audit adds no runtime functionality. No Room entity, schema, migration, DAO query, report calculation, UI, authentication, backend, sync worker, or backup format was changed. No other branch was modified.

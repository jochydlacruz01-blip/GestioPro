# Enterprise finance, cash and opening-balance semantic audit

## Scope and method

Static review of `GestionProDao.kt` and the visible `MainActivity.kt` call paths on `enterprise-development`. Reviewed expense creation/voiding, cash and bank opening balances, customer/supplier opening-debt payments and reversals, party opening-balance edits, period reports, bank balance queries, and period closing.

This is a source-level audit, not runtime proof. It does not establish behavior of external services or uninspected callers.

## Existing safeguards worth preserving

- `recordExpense` validates category, description, positive amount, supported payment method, identifiers and timestamps; normalizes text; and treats an existing expense ID as an idempotency key only when the complete normalized entity matches.
- `voidExpense` records a void timestamp and reason through a conditional update (`voidedAt IS NULL`), preserving the original expense row instead of deleting it.
- Cash and bank opening-balance registration validates date, nonnegative amount, timestamp and ID. A replay with the same ID and exact normalized entity is accepted; a conflicting payload is rejected.
- Customer/supplier opening-debt payments validate method, amount and available debt. When an external reference is supplied, a replay must match the original party, amount, date, note and method, and a reversed payment cannot be replayed as active.
- Opening-debt reversals append a negative ledger row, use a unique `reversalOfPaymentId`, verify the exact reversal payload on replay, and prevent reversing a reversal.
- Editing an opening debt is blocked after any payment-history rows exist, protecting the ledger from silent rewriting.
- Period closing runs in a Room transaction, snapshots sales, collections, purchases, payments, receivables, payables, profit reliability, expenses, refunds and cash-only net flow, and rejects a month already closed.
- Cash and bank balances distinguish cash from transfer movements. The period report also separates cash, non-cash and unclassified movements.

## Findings and Enterprise requirements

### P0 — no authenticated ownership or branch scope

All reviewed DAO operations resolve records by plain IDs, and all reviewed financial aggregates scan local tables without an authenticated tenant or authorized branch context. The report queries, cash opening selection, bank opening selection, opening-debt totals and period-close uniqueness are global within the current database.

**Required target:** every command and query must receive an immutable server-authenticated tenant context and, where applicable, an authorized branch context. Parent rows and referenced parties/accounts must be resolved inside that context. A client-provided tenant or branch identifier alone is not authorization.

### P0 — financial snapshots are global and cannot represent branch-separated books

`periodReport(startInclusive, endExclusive)`, `periodProfit(...)`, `bankBalanceAt(...)`, and the running bank statement query do not accept tenant/branch scope. `period_closings.month` is unique globally, and `periodClosingForMonth` checks only month. Cash and bank opening-balance records likewise have no owner/account/branch key.

**Required target:** define the accounting scope before schema implementation: company-wide treasury versus branch cash/bank accounts, and whether a period closes per branch or per company. Store scope explicitly and include it in uniqueness constraints, aggregates, statements, and close snapshots. A single global month key is insufficient for multiple branches.

### P1 — expense voiding is not replay-idempotent

`voidExpense` rejects a second call once `voidedAt` is populated. The conditional update protects against concurrent double-voiding, but a caller that loses the success response cannot safely replay the same command and receive the original result. The current UI supplies a fresh timestamp at invocation and does not pass a stable reversal command ID.

**Required target:** add a stable void-operation ID/idempotency key and persist the original void result/reason. Exact replay should return the existing result; a conflicting replay must fail. Preserve the original expense and append or link an auditable reversal event rather than deleting it.

### P1 — opening-balance payment retry relies on caller-side recovery

The visible account-payment UI creates an operation key and passes it as `externalReference`. The DAO also compares `paidAt`, note, amount and payment method on duplicate. The UI catch path checks payment history for that operation key, which is a useful recovery mechanism. However, the timestamp is generated at the time of the call, not persisted as part of a durable command before dispatch. Reconstructing a retry with a new timestamp will be treated as a conflicting payload.

**Required target:** persist a complete immutable payment command before execution, including operation ID, timestamp, party, amount, method and normalized note. Replays must reuse the exact payload. Keep the database uniqueness constraint and compare the full payload.

### P1 — reversals are ledger-safe locally but lack scope and a stable caller command

Opening-debt reversal rows have a deterministic `REVERSAL:<originalId>` reference and a unique original-payment link, so the DAO can recognize exact replays. The UI generates `reversedAt` at action time and supplies a reason; a replay with a changed timestamp or reason is rejected. All lookup and totals remain unscoped.

**Required target:** bind reversal to tenant, account, branch/accounting scope, actor, reason and stable command ID. Preserve the exact reversal payload across retries and authorize the original payment within the same scope.

### P1 — opening-balance edit policy needs a formal adjustment workflow

The current policy blocks changing a customer/supplier opening debt once any payment rows exist, including reversal rows. This protects history, but leaves no first-class correction mechanism for legitimate accounting adjustments.

**Required target:** retain the immutability rule and provide an explicit, permission-controlled adjustment ledger with reason, actor, timestamp, scope, and balanced effect. Do not rewrite the original opening amount.

### P1 — cash/bank opening-balance semantics need account identity and reconciliation tests

Cash and bank opening balances are append-only rows selected as the latest effective date/time before the report end. The bank movement query nets transfers, supplier payments, expenses, refunds and reversals. This is a useful foundation, but no bank-account ID or branch ownership exists in the reviewed schema. A company with multiple bank accounts cannot safely use one global bank opening balance.

**Required target:** model cash drawer and bank account identity, currency, tenant, branch/company scope, opening snapshot and reconciliation state. Test same-day multiple openings, late-entered historical openings, transfer-only movements, refunds, voided expenses, and branch isolation.

### P1 — period close is not a scoped or fully idempotent close command

The close method checks for an existing month and then inserts a new random-ID snapshot. Its transaction makes the snapshot atomic, but the month-only uniqueness prevents multiple branch closes and a replay returns an error rather than the prior snapshot. It also has no actor, scope, close-command ID, or explicit reconciliation status.

**Required target:** define close scope and deterministic close command identity. Exact retries should return the existing snapshot; conflicting recalculations after closure should be blocked or handled through a separately authorized reopen/adjustment process with audit history. Include tenant/branch scope in all totals and uniqueness.

## Required verification matrix

1. Two tenants with identical customer/supplier IDs cannot read, pay, reverse, edit, or export each other's balances.
2. Two branches in one tenant have isolated branch balances and reports unless a company-wide permission explicitly requests consolidation.
3. Cash and each bank account reconcile independently; transfers never inflate physical cash.
4. Expense creation, void, payment, reversal and opening-balance commands survive lost responses and process recreation with exact idempotent replay.
5. Conflicting payloads reusing an operation ID are rejected without changing balances.
6. Concurrent duplicate commands create one ledger effect.
7. Opening-balance adjustments preserve the original ledger and require authorization/reason.
8. Period close snapshots are deterministic per scope; exact retry returns the same close; cross-scope closes do not collide.
9. Reports reconcile to source ledgers, including negative reversal rows, refunds, voids and cash/non-cash classification.
10. Migration from Room 28 preserves existing balances and assigns legacy records only after explicit tenant/branch/account mapping.

## Decisions still required before schema 28→29

- Whether opening customer/supplier balances are company-wide or branch-originated with company-wide visibility.
- Whether cash drawers are per branch and how many bank accounts a tenant can register.
- Which expenses are branch-scoped versus corporate.
- Whether period close is per branch, company, or both with separate snapshots.
- Currency/account rules for multi-currency Enterprise.
- Authorized adjustment and period-reopen policy.

## Explicit non-changes

This audit adds no runtime functionality. No Room entity, schema, migration, DAO query, financial calculation, UI flow, authentication, backend, sync worker, or backup format was changed. The existing Emprendedores branch and all other branches were not modified.

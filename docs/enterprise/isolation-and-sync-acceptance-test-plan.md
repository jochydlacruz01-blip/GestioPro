# Enterprise isolation, authorization, migration and synchronization acceptance test plan

**Branch:** `enterprise-development`  
**Design baseline:** `0f7735493ce617b63454ac59e34254920dcc3bb2`  
**Status:** test specification; tests have not yet been implemented or executed.  
**Purpose:** convert the existing architecture and static audits into concrete release-blocking acceptance cases.

## 1. Test environment and fixtures

Create deterministic fixtures in an actual SQLite/Room database and, when the API exists, a disposable server database:

- Tenant A and Tenant B, each with two branches.
- Users: A owner, A branch manager for A-1 only, A cashier for A-1 only, A accountant with A-1/A-2 scope, B owner, suspended A member, revoked A-1 member, and read-only auditor.
- Same-looking business identifiers across tenants where allowed (same SKU, barcode, customer document and external reference in separate tenants).
- Products with fractional milli-unit quantities, different branch costs, zero stock and historical movements.
- Sales, purchases, payments, reversals, returns, expenses, production batches, cash/bank openings, period closes and transfers.
- Duplicate operation IDs, same idempotency key with matching payload, and same key with altered payload.
- A schema-28 legacy fixture with nontrivial balances, returns, voids, historical closings, barcodes and encrypted backup.

All fixture IDs and payloads must be deterministic. Tests must not rely on wall-clock timing or random ordering.

## 2. Relational isolation tests (SQLite/Room)

For every composite relationship, test both valid same-scope insertion and invalid cross-scope insertion with foreign keys enabled.

| ID | Scenario | Expected result |
|---|---|---|
| DB-001 | Tenant A row references Tenant A branch | Accept |
| DB-002 | Tenant A row references Tenant B branch | Reject at database constraint |
| DB-003 | Sale line references sale in same tenant and branch | Accept |
| DB-004 | Sale line references sale in another branch | Reject |
| DB-005 | Sale line references product from another tenant | Reject |
| DB-006 | Payment references sale in same scope | Accept |
| DB-007 | Payment references foreign-tenant or foreign-branch sale | Reject |
| DB-008 | Purchase line references purchase and product in same tenant | Accept |
| DB-009 | Purchase line references product from another tenant | Reject |
| DB-010 | Return line references return, source line and product in same scope | Accept |
| DB-011 | Return line mixes return/source line from different sales or branches | Reject |
| DB-012 | Production consumption references batch and product in same tenant/branch | Accept |
| DB-013 | Barcode alias references product in another tenant | Reject |
| DB-014 | Branch inventory balance references product and branch in same tenant | Accept |
| DB-015 | Branch inventory balance references branch from another tenant | Reject |
| DB-016 | Delete/reassign parent with dependent financial or stock ledger rows | Restrict; preserve history |

The test suite must also inspect the generated Room schema JSON and actual SQLite `PRAGMA foreign_key_list`, `PRAGMA index_list`, and `PRAGMA foreign_key_check`. Annotation-only tests are insufficient.

## 3. Authorization and query isolation tests

Every repository/use-case read and write must be tested with both a permitted context and a denied context. Knowing a valid foreign row ID must not change the outcome.

| ID | Scenario | Expected result |
|---|---|---|
| AUTH-001 | Tenant A owner reads A data | Only A data |
| AUTH-002 | Tenant A owner requests known Tenant B sale/product/customer ID | Deny without confirming foreign-row existence |
| AUTH-003 | A branch manager reads A-1 sale | Allow |
| AUTH-004 | A branch manager reads known A-2 sale | Deny |
| AUTH-005 | A cashier requests company-wide aggregate by omitting branch | Deny |
| AUTH-006 | A accountant reads explicitly assigned A-1/A-2 report | Allow within A only |
| AUTH-007 | A user requests B branch using client-supplied branch ID | Deny |
| AUTH-008 | Suspended membership uses cached session | Deny online |
| AUTH-009 | Revoked branch assignment attempts a new write | Deny within documented revocation SLA |
| AUTH-010 | Read-only auditor calls mutation through alternate endpoint | Deny |
| AUTH-011 | Read permission used to request CSV/PDF export | Deny unless export permission exists |
| AUTH-012 | Administrator attempts owner-only ownership/billing action | Deny |
| AUTH-013 | User attempts to approve own high-risk operation when maker-checker is enabled | Deny |
| AUTH-014 | Missing, malformed, stale or ambiguous scope | Fail closed |
| AUTH-015 | Resource belongs to another tenant but shares same local numeric ID | Deny; no cross-scope lookup |

## 4. Domain workflow isolation

For each workflow, execute the same command in Tenant A and Tenant B using overlapping local IDs. Confirm all reads, writes, derived totals and history remain inside the requested scope.

### Sales and finance
- Create sale with lines and initial payment.
- Register additional payment; retry same operation.
- Reverse payment; retry reversal.
- Cancel unpaid sale.
- Create sale return, including partial and cumulative return limits.
- Verify customer balance, cash, bank, daily/monthly totals and period close.

### Purchases and supplier finance
- Create purchase with lines and initial payment.
- Register/reverse supplier payment.
- Cancel unpaid purchase.
- Create partial purchase return.
- Verify supplier balance, payable aging, cash/bank and period close.

### Inventory and production
- Create branch-specific stock balance.
- Sell, purchase, adjust, return and produce stock in A-1.
- Verify A-2 and Tenant B balances do not change.
- Create transfer A-1 → A-2; verify dispatch, in-transit and receipt states.
- Reject transfer A-1 → Tenant B branch.
- Retry dispatch/receipt and verify no duplicate stock.
- Test concurrent sale/adjustment/receipt against the same balance.
- Verify fractional milli-unit precision and cost valuation reconciliation.

### Expenses, cash and banking
- Record/void expense in A-1.
- Record cash opening balance and bank opening balance under the approved treasury scope.
- Verify branch cash and company treasury aggregation rules.
- Reject duplicate or cross-tenant external references.
- Close period independently for A-1 and A-2; reject duplicate close for same tenant/branch/month.

## 5. Outbox, inbox and offline tests

| ID | Scenario | Expected result |
|---|---|---|
| SYNC-001 | Domain write and outbox insert commit | Both persist atomically |
| SYNC-002 | Domain transaction rolls back | No outbox event remains |
| SYNC-003 | Process dies after commit before send | Event is sent after restart |
| SYNC-004 | Worker dies while holding lease | Lease expires and another worker retries |
| SYNC-005 | Server accepts but response is lost | Retry returns original acknowledgement; no duplicate effect |
| SYNC-006 | Same idempotency key and same payload | Original result returned |
| SYNC-007 | Same idempotency key and different payload | Hard conflict and security/integrity alert |
| SYNC-008 | Same event delivered twice | Inbox applies effect once |
| SYNC-009 | Event sequence gap | Defer/reconcile; never skip silently |
| SYNC-010 | Duplicate event ID with different digest | Reject and raise integrity incident |
| SYNC-011 | Transient network/server failure | Bounded exponential retry with jitter |
| SYNC-012 | Permanent validation/authorization failure | Block; no endless retry |
| SYNC-013 | Outbox reaches age/attempt threshold | Dead-letter/reconciliation state; never silently delete |
| SYNC-014 | Offline grant expired | New protected commands denied |
| SYNC-015 | Offline grant tenant/branch/permission mismatch | Deny locally and server-side |
| SYNC-016 | Membership revoked while device offline | Server rejects queued protected command on reconnect; client shows authoritative rejection |
| SYNC-017 | Device clock moved backwards | Grant expiry cannot be extended by clock rollback |
| SYNC-018 | App process restarts with pending dependencies | Preserve dependency order and operation identity |
| SYNC-019 | Two devices update same catalog aggregate version | Explicit optimistic concurrency conflict |
| SYNC-020 | Two devices sell/adjust same stock concurrently | Server-side atomic ledger decision; no last-write-wins balance |

Financial and inventory commands must never resolve conflicts through last-write-wins.

## 6. Reports, exports, backup and restore

- Report queries require immutable tenant/branch scope, actor, permission, date range, timezone, currency and snapshot/cursor.
- Page boundaries must not mix tenant, branch, currency or snapshot versions.
- Aging reports must reconstruct balances as of the requested cutoff using the approved event model.
- CSV summary and detail must use a consistent snapshot.
- Formula-like CSV values must be safely escaped.
- Export authorization is independent from screen-read authorization.
- Tenant backup contains only the selected tenant and its assets; branch backup contains only its authorized scope plus explicitly required shared master data.
- Restore into another tenant is rejected unless an explicit, separately authorized import workflow is used.
- Legacy schema-28 backup requires explicit tenant/initial-branch confirmation and migration receipt.
- Interrupted restore/migration must recover to the complete pre-operation state or resume from a verified checkpoint.
- Verify photo/object storage paths and manifest references cannot cross tenant ownership.

## 7. Migration and data preservation tests

For every supported source schema and legacy backup format:

1. Record row counts, key financial totals, payment/reversal totals, return totals and stock quantities before migration.
2. Run preflight ownership/orphan/duplicate checks.
3. Confirm tenant and initial branch explicitly.
4. Execute forward-only migration on a copy.
5. Verify primary IDs and historical snapshots are preserved.
6. Reconcile every product's milli-unit stock into the initial branch balance exactly.
7. Verify historical stock movements are not replayed as new current stock.
8. Verify no orphaned or cross-scope relationships.
9. Simulate interruption at each migration checkpoint and recovery.
10. Restore encrypted backup before and after migration.
11. Confirm retry does not duplicate opening inventory or migration ledger entries.
12. Verify all original totals and export outputs against approved tolerances.

Never edit historical migrations 1→28. The 28→29 migration remains blocked until domain decisions, fixtures and expected reconciliation values are approved.

## 8. CI and release gates

Required validation for every implementation PR/commit:

- Kotlin compilation and unit tests.
- Room schema export diff and migration registry test.
- Actual SQLite composite-FK/index tests.
- Instrumented tests on a pinned supported Android emulator.
- Device-level smoke tests on supported physical Android hardware before release.
- Lint/static analysis and dependency/security review.
- Server integration and authorization tests when backend endpoints exist.
- Retry/replay, concurrency and restore recovery suites.
- No merge/release while any P0 isolation test is missing or failing.

A green Android build alone does not prove tenant isolation. A successful test run on an earlier commit does not validate a later commit.

## 9. Current status and limits

At the design baseline, the reviewed Android source still has a single-business Room v28 persistence model and no represented Enterprise runtime backend, authenticated tenant context, branch authorization, outbox/inbox, or sync worker. Existing DAO/math/backup tests are regression foundations, not multi-tenant security evidence.

This plan defines acceptance criteria only. It does not claim these tests have been implemented or passed, and it does not change application code, Room schema, business calculations, backup formats, or any branch other than `enterprise-development`.

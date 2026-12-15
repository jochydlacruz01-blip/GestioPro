# Enterprise Compose-to-DAO call-site inventory

**Branch:** `enterprise-development`  
**Reviewed baseline:** `f90e0f1f4251a9b709c8277d8dcb2e5293ac7566`  
**Source:** `android/app/src/main/java/com/gestiopro/app/MainActivity.kt`  
**Status:** static call-site inventory; no source behavior changed.

## 1. Finding

The persistence boundary is not limited to the top-level screen. Nine Compose functions in MainActivity declare a `GestionProDao` parameter, and several execute database queries themselves from `LaunchedEffect` or coroutine scopes. This makes the DAO a UI dependency and allows child composables to perform persistence operations without passing through a single application service.

The inventory is based on direct type/signature matches in the reviewed file. It is not a complete repository-wide call graph.

## 2. Compose functions receiving the DAO

| Function | Observed persistence responsibility | Target replacement |
|---|---|---|
| `SaleReturnHistoryInline` | Loads sale return history | Read-only sale history query interface |
| `PurchaseLineHistoryInline` | Loads purchase lines and current product stock | Purchase detail query interface |
| `PurchaseReturnHistoryInline` | Loads purchase return history | Read-only purchase history query interface |
| `SaleReceivableHistoryCard` | Loads sale payment and return history | Receivable detail query interface |
| `SupplierPayableHistoryCard` | Loads supplier payment and purchase return history | Payable detail query interface |
| `AccountStatementPanel` | Loads customer/supplier statements and reversal history; related actions are coordinated from UI | Account statement query + authorized reversal use case |
| `BarcodeScanButton` | Resolves scanned barcode to active product | Catalog lookup interface |
| `MultiItemTransactionEditor` | Reads barcode/product data while composing a sale/purchase; save callback is supplied separately | Catalog lookup interface; save only through sale/purchase use case |
| `StockAdjustmentEditor` | Uses barcode lookup and invokes save callback for inventory adjustment | Catalog lookup interface; adjustment use case |
| `OpeningBalancePaymentEditor` | Loads open customer/supplier opening balances; save callback is supplied separately | Opening-balance query interface; payment use case |

There are ten listed functions. The source scan found ten distinct DAO-typed composable signatures; earlier draft notes saying nine were a counting error.

## 3. Specific architectural risks

### UI-owned query logic
Several components run DAO calls inside Compose effects. This couples rendering lifecycle to persistence and makes it harder to inject authenticated tenant/branch scope consistently.

### Raw DAO capability passed through component tree
A component that receives `GestionProDao` can call any public DAO method, not just the query it needs. A future developer can accidentally add an unscoped write to a read-oriented component.

### Mixed query and command responsibilities
The transaction editor receives a DAO for catalog/barcode lookups while its save callback performs the business transaction. This split means catalog reads and transaction commands can be authorized under different rules unless the application layer owns both.

### Cross-record reads
The purchase line history reads purchase lines and then resolves current product stock by product ID. In Enterprise, both records must be resolved under the same tenant and authorized branch/company scope. A valid line ID must not permit a lookup of a product outside the parent transaction's tenant.

### Account reversal authority
The account statement component loads histories and presents reversal actions. A reversal must be authorized as a financial command, not inferred from the ability to display the statement or from local device unlock.

## 4. Recommended UI contract

Compose components should receive:
- immutable display state;
- narrow query interfaces for the exact information they render;
- intent callbacks for commands.

They should not receive:
- `GestionProDatabase`;
- `GestionProDao`;
- generic persistence objects that expose unrelated tables or write methods;
- caller-supplied tenant/branch IDs treated as authorization.

The application service should own command validation, trusted context acquisition, permission checks, transaction execution, idempotency and audit/outbox behavior.

## 5. Refactor order

1. Introduce read-only query interfaces for catalog, account history, transaction detail, and opening-balance lists.
2. Replace DAO parameters on display/history composables with those interfaces or immutable state.
3. Replace DAO parameters on editors with narrow catalog lookup interfaces.
4. Route save/reversal callbacks through named application use cases.
5. Add a static architecture test that prevents `GestionProDao` and `GestionProDatabase` references from the Compose/UI package.
6. Prove parity against existing single-business behavior before adding tenant/branch filtering.

Do not combine this boundary refactor with Room schema migration, currency changes, inventory valuation changes, or financial formula changes.

## 6. Limits

This is source-level static analysis of MainActivity. It does not cover indirect wrappers, other Kotlin files, runtime DI, or server-side authorization. No code, schema, calculations, UI, backups, authentication or synchronization was modified.

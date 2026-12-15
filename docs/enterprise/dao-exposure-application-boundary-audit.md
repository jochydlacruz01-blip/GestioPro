# Enterprise DAO exposure and application-boundary audit

**Branch:** `enterprise-development`  
**Reviewed baseline:** `7994a905170d549edd33580f2c20f5fa08d85c80`  
**Sources:** `MainActivity.kt`, `GestionProDao.kt`, `GestionProDatabase.kt`  
**Status:** static application-boundary audit; no runtime behavior changed.

## 1. Executive finding

The current Android application exposes the Room database and its unrestricted DAO directly to the Compose application layer. This is acceptable as a simple local single-business architecture, but it is not a safe Enterprise authorization boundary.

The UI layer can:
- obtain `GestionProDao` from `database.gestionProDao()`;
- call transactional business operations directly;
- call primitive insert/update methods directly;
- pass the raw DAO into child composables/editors for further reads and writes.

There is no repository/use-case boundary in the reviewed source that centrally derives and enforces authenticated tenant and branch scope for every operation.

This is a P0 Enterprise architecture blocker. It is not evidence that the current single-business local edition is malfunctioning.

## 2. Direct evidence in MainActivity

The reviewed source contains the following patterns:

| Location | Observed pattern | Enterprise concern |
|---|---|---|
| MainActivity lines 145–170 | Database opened from `GestionProDatabase.getInstance(applicationContext)` after device unlock | Device unlock gates local DB availability; it is not an account membership or tenant authorization context |
| Lines 376–382 | Direct DAO acquisition for financial-operation check and currency change | UI performs persistence-level policy checks |
| Lines 1618–1627 | Customer creation calls `insertCustomer` directly | Primitive write bypasses a domain-level authorized use case |
| Around lines 1740–1749 | Customer active state changed through DAO; raw DAO passed to account statement panel | UI/child component receives unrestricted persistence capability |
| Around lines 1772–1775 | Raw DAO passed to stock adjustment editor; callback calls `adjustStock` | Scope and permission enforcement are not centralized at the application boundary |
| Around lines 2111–2123 | Raw DAO passed to sales editor; callback builds sale and calls `createSaleWithInitialPayment` | Business operation is atomic but has no authenticated tenant/branch scope |
| Around lines 2188–2197 | Raw DAO passed to purchase editor; callback calls `createPurchaseWithInitialPayment` | Same missing trusted scope |
| Around lines 2140–2145 and 2213–2214 | Raw DAO passed to return/history composables | Child UI can query persistence directly |

This is a representative set of source locations, not a complete list of every DAO reference. The earlier lexical scan found 89 distinct DAO method names referenced in MainActivity.

## 3. Primitive persistence operations

The DAO exposes low-level operations alongside higher-level transactional methods. Examples include:
- `insertCustomer`, `insertProduct`, `insertProductBarcode`;
- `updateProductStockAndCost`;
- `setCustomerActive`, `setSupplierActive`, `setProductActive`;
- direct product/customer/supplier detail updates;
- insert methods for sale, purchase, payment, return, and stock movement records;
- low-level stock increment/decrement and cancellation/return helpers.

Some are intended as internal transaction primitives, but Kotlin visibility does not currently enforce that architectural intention: they are public DAO methods and can be called by any holder of the DAO. The UI's direct `insertCustomer` call demonstrates that at least one primitive write is used outside a dedicated domain transaction.

A tenant-aware DAO alone will not solve this if UI code can continue to invoke lower-level methods without passing through authorization and validation.

## 4. Device unlock is not Enterprise identity

The database is made available after local device authentication. This protects access to the local application session, but it does not establish:
- which Enterprise user is signed in;
- which tenant the user belongs to;
- which branches the membership authorizes;
- which role/permissions are active;
- whether membership has been revoked or policy changed.

The Enterprise application boundary must obtain an authenticated identity and server-validated membership before creating a trusted tenant/branch context. A local biometric/device credential must not be treated as proof of server-side membership.

## 5. Required target architecture

Introduce a narrow application/domain boundary between Compose and Room:

1. **UI:** sends user intent and display data; does not receive a Room DAO.
2. **Use cases/application services:** expose named operations such as create sale, record payment, adjust stock, export report, and close period.
3. **Authorization context provider:** supplies immutable authenticated actor, tenant, branch/company scope, permission and policy version.
4. **Repositories:** accept the trusted context and enforce scoped reads/writes.
5. **DAO:** remains an implementation detail of repositories; raw DAO is not injected into composables.
6. **Backend:** independently verifies identity, membership, tenant/branch access and sensitive permissions for cloud-authoritative operations.

For offline operation, a locally cached signed grant may authorize only the exact tenant, membership, device, branches, permissions, operation limits and validity window encoded in the grant. It must not be a user-editable scope selector.

## 6. Safe migration sequence

Do not replace every UI call in one broad refactor. Use a staged migration:

### Stage 1 — boundary inventory
- Finish the complete call-site map across all production Kotlin files.
- Classify each DAO method as internal primitive, repository query, transactional use case, or test-only operation.
- Identify child composables that currently receive DAO references.
- Record the required tenant/branch/permission context for each operation.

### Stage 2 — introduce interfaces without behavior changes
- Add repository/use-case interfaces with the current single-business behavior behind them.
- Keep existing Room schema, SQL, calculations, and transaction semantics unchanged.
- Add parity tests proving each use case returns the same results as the current DAO path.
- Do not yet claim tenant isolation.

### Stage 3 — remove raw DAO from UI
- Replace composable DAO parameters with narrow state/actions or use-case interfaces.
- Move direct primitive inserts/updates behind named application operations.
- Restrict internal DAO primitives where possible after all callers have been migrated.
- Add architectural tests or static checks preventing new UI-to-DAO dependencies.

### Stage 4 — scope-aware implementation
- Add authenticated tenant/branch context to use cases and repository contracts.
- Implement ownership-aware queries, writes, foreign keys and unique constraints as part of the approved Room migration.
- Add cross-tenant and cross-branch denial tests before enabling multi-tenant data.

## 7. Required acceptance tests

- Compose screens and child components cannot obtain a raw Room DAO.
- Every write is routed through a named application use case.
- A user with no authenticated membership cannot access Enterprise data.
- A user cannot read or mutate a different tenant's records by substituting an ID.
- A branch-scoped user cannot access another branch's inventory, cash, sales, purchases, or reports.
- Company-wide operations require an explicit permission and company-wide scope.
- Revoked/stale membership and expired offline grants fail closed.
- Existing single-business flows retain their exact arithmetic, ordering, and transaction behavior during the boundary refactor.
- No data migration is run as part of the boundary-only stage.

## 8. Explicit non-changes and limits

This audit did not modify:
- Room schema v28, entity definitions, DAO SQL or transaction bodies;
- business calculations, inventory valuation, financial semantics or UI;
- backup/restore format, authentication, network, backend or sync;
- existing production data.

The evidence is static source inspection. It does not prove runtime exploitability or cover every indirect caller. The next audit must inspect all production Kotlin files and child composable signatures before a repository refactor begins.

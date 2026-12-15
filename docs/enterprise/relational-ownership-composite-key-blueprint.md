# Enterprise relational ownership and composite-key blueprint

**Branch:** `enterprise-development`  
**Baseline:** Room schema 28  
**Status:** implementation blueprint; no entity, DAO, migration, or runtime behavior changed.

## 1. Design objective

Every persisted business row must have an explicit, enforceable owner. A query filter alone is not an isolation boundary. The database relationship model must make cross-tenant references invalid, and branch-owned operations must prove that both the tenant and branch match.

This blueprint extends the approved scope and legacy-backfill contracts. It does not authorize changing historical migrations 1→28.

## 2. Ownership primitives

### Tenant-owned catalog and parties

The following records are owned by a tenant and shared across its branches unless a later domain decision explicitly adds branch-specific metadata:

- customers;
- suppliers;
- product catalog;
- product barcode aliases;
- tenant-level settings and tax/numbering configuration.

Tenant-owned rows use a stable ID and expose a composite parent key:

`UNIQUE(tenantId, id)`

The composite key allows child tables to reference both tenant and parent ID. A globally unique UUID alone is not accepted as proof of ownership.

### Branch-owned operational records

Sales, purchases, expenses, stock movements, production batches, cash opening balances, period closings, and branch-originating payments belong to one branch within one tenant.

Each branch-owned row carries both `tenantId` and `branchId`, with a composite relationship to:

`branches(tenantId, id)`

The branch table must have `UNIQUE(tenantId, id)`. The database must reject a row whose branch belongs to another tenant.

### Inherited-scope detail rows

Lines and child ledger records carry their ownership keys as well as their parent reference, so the database can enforce matching ownership rather than relying only on DAO code.

Example:
- `sales`: `UNIQUE(tenantId, branchId, id)`
- `sale_lines`: composite FK `(tenantId, branchId, saleId)` → `sales(tenantId, branchId, id)`
- `sale_lines`: composite FK `(tenantId, productId)` → `products(tenantId, id)`

Apply the same pattern to purchase lines, payment records, return headers/lines, production consumptions, and other dependent records.

## 3. Target relationship patterns

The following are logical contracts, not copy/paste final DDL. Room entity declarations and generated schema must be verified before implementation.

### Tenant catalog

```sql
CREATE TABLE tenants (
  id TEXT NOT NULL PRIMARY KEY,
  status TEXT NOT NULL,
  createdAt TEXT NOT NULL
);

CREATE TABLE branches (
  id TEXT NOT NULL,
  tenantId TEXT NOT NULL,
  code TEXT NOT NULL,
  name TEXT NOT NULL,
  status TEXT NOT NULL,
  PRIMARY KEY(id),
  UNIQUE(tenantId, id),
  UNIQUE(tenantId, code),
  FOREIGN KEY(tenantId) REFERENCES tenants(id) ON DELETE RESTRICT
);

CREATE TABLE products_enterprise (
  id TEXT NOT NULL PRIMARY KEY,
  tenantId TEXT NOT NULL,
  sku TEXT NOT NULL,
  name TEXT NOT NULL,
  priceCents INTEGER NOT NULL,
  UNIQUE(tenantId, id),
  UNIQUE(tenantId, sku),
  FOREIGN KEY(tenantId) REFERENCES tenants(id) ON DELETE RESTRICT
);
```

The actual Enterprise entities should evolve the existing table names or use an explicitly versioned migration plan; the illustrative `products_enterprise` name is not a mandate to rename the existing `products` table.

### Branch-owned transaction and detail

```sql
CREATE TABLE sales_enterprise (
  id TEXT NOT NULL PRIMARY KEY,
  tenantId TEXT NOT NULL,
  branchId TEXT NOT NULL,
  customerId TEXT,
  totalCents INTEGER NOT NULL,
  createdAt TEXT NOT NULL,
  UNIQUE(tenantId, branchId, id),
  FOREIGN KEY(tenantId, branchId)
    REFERENCES branches(tenantId, id) ON DELETE RESTRICT,
  FOREIGN KEY(tenantId, customerId)
    REFERENCES customers(tenantId, id) ON DELETE RESTRICT
);

CREATE TABLE sale_lines_enterprise (
  id TEXT NOT NULL PRIMARY KEY,
  tenantId TEXT NOT NULL,
  branchId TEXT NOT NULL,
  saleId TEXT NOT NULL,
  productId TEXT NOT NULL,
  quantityMilliUnits INTEGER NOT NULL,
  lineTotalCents INTEGER NOT NULL,
  FOREIGN KEY(tenantId, branchId, saleId)
    REFERENCES sales_enterprise(tenantId, branchId, id) ON DELETE CASCADE,
  FOREIGN KEY(tenantId, productId)
    REFERENCES products_enterprise(tenantId, id) ON DELETE RESTRICT
);
```

The same constraints must be represented in Room `@ForeignKey(parentColumns=..., childColumns=...)` and parent composite unique indexes. The parent column order must match the foreign key column order exactly.

## 4. Relationship coverage matrix

| Domain | Required owner columns | Required composite relationships |
|---|---|---|
| Customers / suppliers | tenantId | tenant parent; child operational records must reference same tenant |
| Products / barcodes | tenantId | barcode → product by tenantId + productId |
| Sales | tenantId, branchId | branch; optional customer by tenantId + customerId |
| Sale lines | tenantId, branchId | sale by tenant+branch+saleId; product by tenant+productId |
| Payments | tenantId, branchId | sale by tenant+branch+saleId |
| Purchases | tenantId, branchId | branch; optional supplier by tenant+supplierId |
| Purchase lines | tenantId, branchId | purchase by tenant+branch+purchaseId; product by tenant+productId |
| Supplier payments | tenantId, branchId | purchase by tenant+branch+purchaseId |
| Sales returns | tenantId, branchId | source sale by tenant+branch+saleId |
| Sales return lines | tenantId, branchId | return, original sale line, and product all in same scope |
| Purchase returns | tenantId, branchId | source purchase by tenant+branch+purchaseId |
| Purchase return lines | tenantId, branchId | return, original purchase line, and product all in same scope |
| Stock ledger / balances | tenantId, branchId | branch and tenant product |
| Production batches | tenantId, branchId | branch and produced tenant product |
| Production consumptions | tenantId, branchId | batch and consumed tenant product |
| Expenses / cash / closings | tenantId, branchId | branch |
| Opening-balance payment ledgers | tenantId plus originBranchId | tenant customer/supplier and origin branch |
| Bank opening balances | explicit treasuryScope + tenantId; branchId only if branch-owned | tenant; branch when scope=BRANCH |
| Audit events | tenantId; branchId nullable only for tenant-wide events | tenant, optional branch, actor/membership reference |
| Sync outbox/inbox | tenantId, branchId nullable only for tenant-wide events | owner context and aggregate identity |

## 5. Tenant-scoped uniqueness policy

Current Room 28 has several single-column unique indexes. In Enterprise, uniqueness must be defined within an ownership namespace:

| Existing key | Enterprise uniqueness contract |
|---|---|
| `products.sku` | `UNIQUE(tenantId, normalizedSku)`; same SKU may exist in different tenants. |
| `product_barcodes.barcode` | `UNIQUE(tenantId, normalizedBarcode)`; preserve case-insensitive comparison and explicitly define trimming/normalization. |
| `customers.document` | `UNIQUE(tenantId, normalizedDocument)`; null/blank semantics must be explicit. |
| `suppliers.document` | `UNIQUE(tenantId, normalizedDocument)`; separate customer and supplier namespaces remain separate unless product requirements say otherwise. |
| `payments.externalReference` | Tenant-scoped idempotency key; retain payment-domain namespace. |
| `supplier_payments.externalReference` | Tenant-scoped idempotency key; separate from customer payments unless a unified payment provider contract requires shared namespace. |
| Opening-balance payment external references | Tenant-scoped, ledger-specific uniqueness. |
| `production_batches.operationId` | `UNIQUE(tenantId, operationId)`; branch may be included only if the operation ID is intentionally branch-local. |
| `period_closings.month` | `UNIQUE(tenantId, branchId, month)`. |
| Reversal reference | Unique within the originating ledger and tenant; must also reference an existing payment in the same ledger and party scope. |

Do not use a global unique index for a business identifier unless a documented global namespace requires it. Do not weaken existing uniqueness until collision analysis and migration tests pass.

## 6. Query and write contract

Every DAO method that reads or mutates business data must receive an immutable, already-authenticated scope object. A UI-selected tenant or branch ID is a selector, not proof of authorization.

Required checks:
1. Authenticate actor identity outside the Room database.
2. Resolve active tenant membership and permissions from a trusted authority.
3. Resolve branch assignment for branch-scoped actions.
4. Construct an immutable `AuthorizedBusinessScope` with tenant, optional branch, actor, membership/version and allowed permission.
5. DAO/repository requires this scope and includes tenant and branch predicates in every query.
6. Writes verify referenced parent and child records under the same scope.
7. Sensitive mutations create audit and outbox records atomically with the business mutation.
8. Server revalidates authorization for cloud operations; local scope alone is not trusted by the server.

No public DAO method should accept an unvalidated `tenantId` or `branchId` string as its only authorization argument.

## 7. Inventory-specific ownership

Do not retain `ProductEntity.stockMilliUnits` as the authoritative quantity once branch inventory is activated.

Target structure:
- tenant product catalog;
- branch/product balance with `UNIQUE(tenantId, branchId, productId)`;
- append-only stock movement ledger;
- movement source/idempotency key scoped to tenant;
- composite FKs to branch and tenant product;
- concurrency-safe balance update or ledger projection transaction.

Transfers must have an explicit transfer aggregate and source/destination branch identities within one tenant. Dispatch and receipt events are separately recorded. A transfer must never create stock in another tenant.

## 8. Security and test requirements

Negative tests are mandatory, not optional:
- Tenant A cannot query or mutate Tenant B even when it knows a valid row ID.
- Branch A cannot query or mutate Branch B without a valid branch assignment and permission.
- A sale line cannot reference a product from another tenant.
- A sale line cannot reference a sale in another branch.
- A return line cannot reference a return and source line from different sales.
- A purchase line and supplier payment cannot cross tenant/branch ownership.
- A barcode cannot be claimed by two products in the same tenant after normalization.
- Replayed sync events do not duplicate payments, transfers, or inventory movements.
- Revoked membership/branch assignment prevents new writes and follows a documented offline revocation policy.

For each relationship, test both valid same-scope inserts and rejected cross-scope inserts against an actual Room/SQLite database with foreign keys enabled.

## 9. Implementation sequencing

1. Finalize open domain decisions in the ownership and backfill contracts.
2. Add tenant/branch identity and membership design with no business-data mutation.
3. Add migration fixtures and cross-scope SQLite tests before changing production entities.
4. Implement schema changes in a forward-only migration after preflight collision and ownership checks.
5. Convert inventory to branch balances and reconcile exact quantities/costs.
6. Refactor DAO methods and callers to require authorized scope; do not leave legacy unscoped entry points reachable.
7. Scope exports, backups, audit events, and sync envelopes.
8. Run unit, Room migration, instrumented, lint, and negative isolation suites before enabling Enterprise workflows.

## 10. Unresolved domain choices

The following cannot be guessed in code:
- customer/supplier opening-balance payment visibility: tenant-wide or filtered by origin branch;
- bank account ownership: corporate treasury or branch-owned;
- SKU and barcode normalization rules and whether blank values are allowed;
- whether customer/supplier contact data can be shared across branches and who can edit it;
- whether production operation IDs are unique per tenant or branch;
- the approved valuation semantics for the legacy product cost field.

Until these are decided, the schema design remains a blueprint and no 28→29 migration should be generated.

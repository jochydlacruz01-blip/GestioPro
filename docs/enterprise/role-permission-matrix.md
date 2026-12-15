# Enterprise role and permission matrix

Status: normative authorization design for the Enterprise implementation. This document defines the first reviewable permission baseline; it does not grant permissions in the current Android app and does not replace server-side authorization.

## 1. Enforcement rules

1. Deny by default. An action is allowed only when the authenticated user has an active membership in the resolved tenant, an applicable role grant, any required branch assignment, and any required step-up approval.
2. Tenant and branch scope are derived from the authenticated session and server-side membership records. A client-supplied tenantId, branchId, role, permission list, or owner identifier is never authoritative.
3. A branch-scoped role cannot gain company-wide access by omitting branchId, requesting an aggregate report, or invoking a different endpoint.
4. Company-wide access is an explicit scope grant. It is not inferred from being able to access one branch.
5. Read access does not imply export access. Export, bulk download, restore, user administration, and financial reversals are separately authorized actions.
6. Sensitive writes require server-side validation of period state, entity ownership, balance/stock invariants, idempotency, and approval policy.
7. Role grants are additive only within the user's assigned scope; explicit deny rules, membership suspension, branch removal, and permission revocation take precedence.
8. Every privileged decision records actor, tenant, scope, resource, action, outcome, policy version, and correlation ID in the audit trail.

## 2. Role definitions

- **Owner**: accountable tenant owner. May administer tenant settings, branches, memberships, billing administration, and company-wide operations. Cannot bypass immutable ledger rules or integrity checks.
- **Administrator**: manages day-to-day tenant configuration and people. Does not automatically receive owner-only transfer of ownership, billing ownership, or destructive tenant lifecycle permissions.
- **Branch manager**: manages an assigned branch's operations, staff assignments where delegated, and branch reports. No access to other branches unless separately assigned.
- **Cashier**: performs point-of-sale operations and permitted payment/refund workflows in assigned branches. No catalog, user, or company configuration administration.
- **Inventory operator**: receives, adjusts, transfers, and counts stock within assigned branches, subject to approval thresholds. No access to financial customer data beyond fields operationally required.
- **Accountant**: reads financial records and produces authorized financial reports across explicitly assigned scope; may record approved accounting adjustments if granted. Does not automatically administer inventory or users.
- **Read-only auditor**: read-only access to explicitly assigned scope and audit evidence. Cannot create, update, reverse, export, or administer unless a separate narrowly scoped grant is issued.

## 3. Permission matrix

Legend: **A** = allowed within the assigned scope; **C** = conditional on policy, threshold, period state, or approval; **R** = read only; **—** = denied by default. All entries remain subject to tenant membership and branch scope.

| Capability | Owner | Administrator | Branch manager | Cashier | Inventory operator | Accountant | Read-only auditor |
|---|---:|---:|---:|---:|---:|---:|---:|
| View tenant profile and settings | A | A | R | — | — | R | R |
| Change tenant-wide settings | A | C | — | — | — | — | — |
| Create/disable branches | A | C | — | — | — | — | — |
| View assigned branch dashboard | A | A | A | C | C | A | R |
| View other branches | A | A | — | — | — | C | C |
| Manage memberships and role grants | A | C | C | — | — | — | — |
| Transfer tenant ownership | A* | — | — | — | — | — | — |
| View customer/supplier directory | A | A | A | C | C | A | R |
| Create/update customer/supplier | A | A | C | C | — | C | — |
| View product catalog | A | A | A | A | A | R | R |
| Create/update product catalog | A | A | C | — | C | — | — |
| Create/maintain barcode aliases | A | A | C | — | A | — | — |
| Create sales and collect payments | A | A | A | A | — | — | — |
| Void/reverse sale or payment | C | C | C | C | — | C | — |
| Apply discount/price override | A | C | C | C | — | — | — |
| Create purchase orders/receipts | A | A | A | — | C | C | — |
| Record supplier payment | A | A | C | — | — | C | — |
| Perform stock count/adjustment | A | A | C | — | C | R | R |
| Approve high-value stock adjustment | A | C | C* | — | — | — | — |
| Create/approve/receive transfer | A | A | C | — | C | R | R |
| Manage production batches | A | A | C | — | C | R | R |
| View cash and bank balances | A | A | C | C | — | A | R |
| Open/close branch cash session | A | A | A | C | — | R | R |
| Record expenses | A | A | C | — | — | C | — |
| Close accounting period | A | C | — | — | — | C | R |
| View financial reports | A | A | C | — | — | A | R |
| Export reports/data | A | C | C | — | C | C | C |
| View audit events | A | A | C | — | C | C | R |
| Restore tenant/branch backup | C | C | — | — | — | — | — |
| Manage devices/offline grants | A | C | C | — | C | — | R |
| Manage subscription/billing owner | A* | — | — | — | — | — | — |

* Owner-only operations require strong re-authentication and, where applicable, out-of-band confirmation or a second-owner recovery process. A branch manager may approve a stock adjustment only when the tenant policy explicitly delegates that threshold. These permissions never authorize ledger mutation or deletion of historical events.

## 4. Scope and approval constraints

### Branch assignment
- Branch manager, cashier, and inventory operator access is limited to active branch assignments.
- Accountant and auditor scope must be explicit: selected branches or company-wide. A role name alone does not confer company-wide visibility.
- Owner and administrator may have tenant-wide access, but every branch mutation still names and validates the target branch.
- Shared customer, supplier, and product catalogs are tenant-owned. Their visibility does not expose branch financial transactions or stock balances.

### High-risk actions
The following actions require policy evaluation beyond the base role:
- sale/payment reversal, refund, purchase reversal, supplier-payment reversal;
- stock adjustment above configured quantity/value threshold;
- transfer approval, dispatch, receipt discrepancy resolution;
- period close/reopen;
- backup restore, bulk export, membership role escalation;
- tenant ownership transfer and billing-owner changes.

Approval policies must define amount/quantity thresholds, allowed approver roles, whether maker-checker separation is required, expiration, and audit evidence. A user must not approve their own high-risk operation when maker-checker is enabled.

### Data minimization
- Cashiers see only customer fields required to complete a sale and payment.
- Inventory operators see product, quantity, location, and supplier fields required for stock operations; financial account details remain restricted.
- Auditors receive read-only projections and evidence, not mutation-capable DAO access.
- Export permission is independent from read permission and must specify data categories, scope, date range, and reason where policy requires it.

## 5. Authorization decision contract

Every protected command must be evaluated against a server-derived immutable context containing:
- authenticated actor ID and active session/device;
- tenant ID and active membership ID/status;
- effective role grants and policy version;
- target branch or explicit company-wide scope;
- action and resource type/ID;
- required approval state and risk classification.

Decision sequence:
1. Authenticate actor and validate session/device.
2. Resolve active tenant membership; reject suspended, expired, or revoked membership.
3. Resolve the target resource from storage and derive its tenant/branch ownership.
4. Verify requested scope matches resource ownership and actor assignment.
5. Evaluate permission and explicit deny rules.
6. Evaluate period, approval, threshold, and separation-of-duties constraints.
7. Execute the domain transaction with ownership checks and idempotency.
8. Persist audit evidence in the same transaction or through a durable transactional outbox.
9. Return only data authorized for the resolved scope.

Missing context, ambiguous scope, stale membership, failed approval, or ownership mismatch must fail closed.

## 6. Required negative tests

- A cashier cannot read or mutate another branch's sale by guessing its ID.
- A branch manager cannot query company-wide totals by omitting branch scope.
- A user removed from a branch loses access on the next authorized request, including online sessions.
- A suspended membership cannot use cached role grants or an offline grant beyond its signed validity/revocation policy.
- Read-only auditor cannot invoke writes through alternate endpoints, exports, restore, or bulk actions.
- Read permission alone cannot export sensitive records.
- Administrator cannot transfer tenant ownership or alter billing owner.
- A user cannot approve their own high-risk operation when maker-checker is enabled.
- Cross-tenant and cross-branch resource IDs are rejected without disclosing whether the foreign resource exists.
- Role changes, branch assignment changes, and revocations invalidate stale authorization caches within the defined revocation SLA.

## 7. Decisions still requiring product policy

Before implementation, define numeric approval thresholds, maker-checker defaults, offline revocation SLA, accountant adjustment permissions, branch-level customer/supplier visibility, auditor export policy, and recovery procedure when no active owner remains. These values must be explicit tenant policy, not hard-coded assumptions.

## 8. Implementation boundary

This is a design artifact only. It does not add role tables, endpoints, screens, or permissions to the current app. The Room v28 schema, historical migrations, DAO behavior, and Emprendedores branch remain unchanged.
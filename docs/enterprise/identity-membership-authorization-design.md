# Enterprise identity, membership and authorization design

**Branch:** `enterprise-development`  
**Baseline:** `545fbd373f8f92d90e88063d0fdee997eeaaeeef`  
**Status:** design contract only; no authentication or authorization code is active.

## 1. Security objective

A user may belong to more than one company and may have access to one or more branches within each company. Every read and write must be evaluated against the authenticated user, an active company membership, the requested branch scope, and the permission required by the operation.

A company or branch identifier supplied by the Android client is a selector, not proof of authorization. The backend must independently validate it for every request. Local offline operation must use a previously issued, verifiable authorization grant and must not manufacture membership or permissions.

## 2. Core identity model

### Tenant / Company
- `tenantId`: immutable opaque identifier.
- Legal and display names, tax identifiers, status, created/updated timestamps.
- Tenant-level configuration, including base currency and policies.
- Lifecycle state: pending, active, suspended, closed.

### Branch
- `branchId`: immutable opaque identifier.
- `tenantId`: mandatory parent.
- Branch code unique within tenant, name, address/contact metadata, timezone, status.
- Optional designation for headquarters; headquarters is still a branch when it performs branch operations.

### User
- `userId`: immutable identity-provider subject.
- Authentication identifiers and account status.
- No implicit company ownership or access based solely on email or device.

### Membership
- `membershipId`, `tenantId`, `userId`, status, invited/accepted/disabled timestamps.
- Unique active membership per tenant/user unless a documented lifecycle requires historical membership rows.
- Membership is the boundary for company access.

### Branch assignment
- `membershipId`, `branchId`, status, validity interval.
- Must validate that the branch belongs to the membership's tenant.
- Company-wide access is a separate explicit grant, not a null branch assignment.

### Role and permission
- Roles are tenant-scoped templates or system-defined immutable roles.
- Permission grants are explicit and versioned.
- Authorization is action-oriented (for example `sales.read`, `sales.create`, `inventory.transfer`, `reports.export.company`, `users.manage`).
- Avoid relying on UI visibility as an authorization control.

### Device and session
- Device registration is tenant/membership aware.
- Session tokens are revocable and short-lived; refresh credentials are protected.
- A device identifier is not a user identity and does not grant access by itself.
- Lost-device revocation must invalidate future synchronization and online requests.

### Audit event
- Immutable event identifier, tenant, actor, membership, optional branch, action, target type/id, timestamp, result, correlation/idempotency key.
- Avoid storing passwords, access tokens, payment secrets, or unnecessary personal data in audit payloads.
- Record denied high-risk operations as well as successful mutations.

## 3. Context contracts

### AuthenticatedTenantContext
Created only after authentication and membership validation. Contains:
- `tenantId`
- `userId`
- `membershipId`
- authorization/claims version
- issued-at and expiry metadata
- server-verified permission set or a reference to a server-side authorization decision

### AuthorizedBranchContext
Derived from an authenticated tenant context and an explicit branch selection. Contains:
- `tenantId`
- `branchId`
- membership and assignment reference
- branch authorization version

Construction must be restricted to the authentication/authorization layer. Callers must not be able to instantiate a trusted context from arbitrary strings.

### CompanyWideContext
A distinct context created only when the membership has an explicit company-wide permission for the requested operation. It must not be represented by `branchId = null` in an otherwise branch-scoped API.

## 4. Authorization flow

1. Authenticate the user with the selected identity provider.
2. Resolve the user identity from the verified token subject.
3. Load and validate active membership in the selected tenant.
4. Resolve active branch assignment or company-wide permission.
5. Evaluate the action permission and resource ownership.
6. Execute the transaction with the resolved immutable context.
7. Write an audit event in the same transaction where feasible.
8. Return only data within the authorized scope.

For sensitive operations (user/role management, exports, backups, restores, inventory transfers, financial adjustments), require explicit permissions and record the decision.

## 5. Role baseline (permission bundles, not hard-coded authority)

| Role template | Typical authority | Restrictions |
|---|---|---|
| Owner | Tenant configuration, memberships, all branches, billing/admin | Cannot bypass immutable audit or security invariants |
| Administrator | Operational configuration and delegated user management | No ownership transfer or billing authority unless separately granted |
| Branch manager | Branch operations, branch reports, branch staff | No other-branch data by default |
| Cashier | Sales, receipts, permitted collections | No supplier administration, role management, or company-wide reports |
| Inventory operator | Stock counts, movements, approved transfers | No financial administration |
| Accountant | Authorized financial ledgers and reports | No user/role administration by default |
| Read-only auditor | Read-only access to explicitly assigned scope | No mutations or exports unless separately granted |

The final role catalog and permissions must be configurable and tested; the table is a starting policy, not executable authorization.

## 6. Offline and synchronization requirements

- Cache only the minimum data required for assigned branches and the user's authorized tasks.
- Offline grants must be signed, scoped to tenant, membership, branch set, device, permissions, and expiry.
- Expired or revoked grants cannot authorize new offline mutations.
- Queue mutations with stable idempotency keys and originating tenant/branch context.
- Server revalidates membership, permissions, resource scope, and business invariants on sync.
- Conflicts must be explicit; never silently apply a mutation to another tenant or branch.
- Revocation and membership suspension must stop subsequent sync acceptance.

## 7. Required negative tests

- User from tenant A cannot read, mutate, export, restore, or reference tenant B data.
- User assigned to branch A1 cannot read or mutate branch A2 data.
- A branch ID belonging to another tenant is rejected even when supplied with a valid tenant ID.
- A disabled membership or branch assignment is rejected.
- A cashier cannot grant roles or access company-wide financial exports.
- A read-only user cannot mutate through alternate DAO/API paths.
- Expired/revoked offline grants cannot submit new operations.
- Replayed synchronization messages are idempotent and do not duplicate financial or inventory effects.
- Audit records cannot be modified by normal application roles.

## 8. Decisions still required before implementation

- Identity provider and account recovery policy.
- Backend deployment and API trust boundary.
- Whether tenant data uses shared tables with tenant keys or isolated databases.
- Offline grace period and revocation behavior.
- Exact role/permission catalog and approval workflow.
- Audit retention, export, and privacy policy.

## 9. Implementation gate

Do not add login screens or tenant columns as isolated changes before the identity provider, backend authorization boundary, persistence strategy, and migration plan are agreed in the architecture. The first implementation slice should be context types and unit tests that cannot be constructed from untrusted UI input, followed by a server-side authorization proof of concept.

No production code, database schema, existing profile, or other branch was changed by this design document.

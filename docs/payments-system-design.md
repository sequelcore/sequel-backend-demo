# Embedded monetary capabilities: proposed system design

**Status:** Proposed, 2026-10-11. Design evaluation, not implemented production
behavior. The [experimental module](../payments/README.md) implements only the
Checkout reference/event/effect slice. No product migration or artifact release.

The product-local [cash evaluation](cash-evaluation.md) now validates receipt,
partial allocation/handoff, refund, concurrency and same-transaction rollback
with pinned pgledger SQL. This is evidence for the internal slice, not acceptance
of its production dependency or public API.

The 2026-10-12 extension separates cash facts from product credit allocation and
validates immediate sale, credit payment and sale refund under actual demo JPA/JDBC
transactions. Real-product permissions, mappings, lock ordering, exact runtime
compatibility and migrations remain adoption gates.

**Question:** How can applications reduce repeated external collection and
internal receipt/custody mechanics without surrendering business ownership or
adding a central financial service?

The [local ADR](decisions/0001-embedded-monetary-capabilities.md) records the
proposed choice. This public technical record owns runtime, consistency, recovery
and adoption gates. Private consumer research and operating policy remain with
their owners. It does not define a final public API or accounting platform.

## Requirements and scope

Serve authorized internal cash receipts, partial debt payments and later custody
handoffs independently from external processor sessions. Distinguish obligation
settlement from where cash is held. Share only mechanisms that pass real consumer
comparison. First external integration uses the injected official Stripe SDK;
applications retain direct SDK access for unsupported capabilities.

| Requirement | Evidence or explicit unknown |
| --- | --- |
| Consumers | Java backends provide first evaluation hosts. Python usage credits are separate units and a future interoperability question. No mandatory portfolio-wide adoption. |
| Tenant isolation | Zero accepted operation, binding, posting or effect crossing tenant scope. Merchant account, holder and product-resource authority validated server-side. |
| Duplicate/conflicting retries | One committed result for identical scoped operation/content; conflicting reuse rejected without mutation. At-least-once delivery with receiver deduplication. |
| Monetary representation | Exact integer minor units plus explicit currency/scale; no floating point or implicit rounding. Bounded amount range and supported currency set must be selected from consumer needs. Usage credits are separate units. |
| Consistency | Strong same-DB receipt/allocation/custody/outbox commit where required. Eventual external provider and effect recovery, with unresolved status visible. |
| Users/concurrency, peak rate | Unknown. No production throughput requirement measured. Capacity examples below are assumptions, not forecasts or benchmarks. |
| Data growth/retention | Unknown, including provider evidence, journal retention and tenant deletion restrictions. No indefinite raw payload retention assumed. |
| Latency/availability | Unknown numeric SLO. Provider latency cannot be hidden behind a local commit guarantee. Local and provider latency measured separately. |
| RPO/RTO | Unknown owner acceptance. Proposed durability objective is no acknowledged local transaction loss during process restart, subject to DB durability. Host-loss RPO requires backup/PITR policy, and RTO requires measured restore. |
| Offline collection | Unknown; unsupported in the first extraction. Device claims cannot be silently treated as final server receipts. |
| Budget/operations | Embedded in each application's existing process/DB. Incremental CPU/RAM and support budget unknown until measured; product owner operates its data and reconciliation. Shared maintainer owns library fixes/releases. |

Initially excluded: generalized invoicing/subscriptions, tax, FX, bank ledger
reconciliation, Connect seller onboarding/payouts, full general accounting,
arbitrary workflow engine, offline synchronization and conversion of usage
credits to currency. Each needs concrete consumer evidence before extending scope.

## Constraints and options

Use the demo's [backend standards](sequel-backend-standards.md): pure domain,
application orchestration, infrastructure adapters, explicit imports, warnings as
errors and meaningful integration tests. Existing module targets Java 21;
compatibility with each consumer's Java/Spring generation needs a build matrix,
not a claim based on this demo alone.

Host-specific runtime budget, state ownership, observability, secret handling,
release and backup policies remain deployment inputs maintained by the operator.
Their source references are recorded in the private cross-product ADR rather
than making this public demo depend on private repositories. PostgreSQL remains
business truth; ephemeral cache state cannot establish settled money.

| Viable option | Gives | Gives up / evaluation result |
| --- | --- | --- |
| Direct SDK + product services / internal helpers | Least extraction risk, immediate product transaction ownership and no new process. | Repeated durable ingestion/recovery work. Retain as baseline and fallback decision if sharing does not simplify whole-system maintenance. |
| Embedded independent capabilities in product DB | Shared recovery and optional journal mechanics; same transaction as debt allocation; no central service. | Shared schema/release responsibility, dependency compatibility and explicit transaction composition. Preferred direction, contingent on evidence gates. |
| Dedicated ledger or billing platform | Independent financial service with richer ledger/billing mechanisms. | Additional durable system and operating surface; product updates require cross-system recovery. No established scale or centralized-balance requirement justifies it now. |

For internal custody, [pgledger SQL functions](https://github.com/pgr0ss/pgledger)
are an unresolved reuse candidate,
not a selected dependency. Compare same-transaction reuse against minimal local
code before owning a parallel journal. The design chooses ownership and process
shape; journal schema and public types remain experimental until that result.

## C4 context

```mermaid
flowchart LR
    customer["Person: customer"]
    staff["Person: cashier / collector / accepting supervisor"]
    operator["Person: product operator"]
    product["System: consuming product\nOwns obligations, authorization and business policy"]
    psp["External system: payment provider\nFirst integration: Stripe"]
    customer -->|"purchase or pay obligation"| product
    staff -->|"authorized receipt, handoff and correction"| product
    product -->|"official SDK: initiate / reconcile"| psp
    psp -->|"signed events and queried state"| product
    operator -->|"inspect unresolved operations / authorize recovery"| product
```

## C4 containers

Repeat this shape per adopting application. Shared library does not mean shared
customer database or cross-product balances.

```mermaid
flowchart TB
    ui["Container: product client / staff UI"]
    psp["External provider"]
    obs["Existing observability platform"]
    subgraph app["Container: one application process"]
        api["Product API: authentication / tenant / authorization"]
        business["Product services: obligation / allocation / session policy"]
        coordination["Embedded external coordination"]
        journal["Optional internal receipt / custody mechanism"]
        worker["Bounded recovery / outbox tasks"]
        sdk["Official SDK adapter"]
    end
    db[("Container: application PostgreSQL\nProduct data + adopted mechanism tables")]
    ui --> api --> business
    business --> coordination
    business --> journal
    business --> db
    coordination --> db
    journal --> db
    coordination --> sdk --> psp
    psp -->|"signed webhook"| api
    worker --> db
    worker --> sdk
    worker -->|"deduplicated business effect"| business
    app --> obs
```

## Data ownership and boundaries

| Owner | Data / responsibility | Interface and callers |
| --- | --- | --- |
| Product | Prices, obligations, allocation policy, fulfillment, access, tenant authorization, POS/route membership, closing/discrepancy decisions. | Authenticated API and application services. Computes trusted amounts; never passes arbitrary client tenant/price as authority. |
| External coordination mechanism | Durable operation intent, provider-account references, normalized verified facts, inbox processing and outbox progress. | Product commands and verified provider adapter events. Does not declare tickets delivered or debt paid on its own. |
| Optional internal mechanism | Receipts and immutable linked custody postings, scoped identity/content fingerprint and audited corrections. | Product-authorized commands; DB adapter joins caller transaction. No obligation balance or closing-policy duplication. |
| Provider adapter | Signature verification, SDK request construction, error classification and capability-specific translation. | Injected instance SDK client; direct SDK remains accessible to consumer. No global API key or counterfeit cash webhooks. |
| Product DB | Durable commit, uniqueness, isolation, journal/inbox/outbox persistence. | Infrastructure adapters only. Product owns database lifecycle; adopted schema migrations have one maintainer/version owner. |
| Worker | Leased execution and retry/reconciliation progress, not financial truth. | Same process initially, bounded concurrency. Product configures scheduling and escalation. |

Logical capability boundaries do not mandate new Gradle modules, ports, tables
or a generic registry. Extract only code exercised by the chosen scenarios. Avoid
one status enum that collapses provider outcome, product settlement and physical
custody. Preserve separate request, receipt, allocation, handoff and correction
identities and links; only introduce types with enforced invariants.

## Consistency and flow contracts

### Internal receipt and allocation

Authenticate and authorize the tenant, obligation and collection holder in the
product. Reserve scoped operation identity with a canonical fingerprint of the
semantically relevant command. Under one product PostgreSQL transaction, validate
remaining debt with a row lock or conditional version/balance update, record the
receipt, apply product allocation, post any required custody delta, and persist
the outbox effect. Commit all or none. Same operation and same fingerprint return
the committed result; changed amount, currency, obligation or holder conflicts.

The infrastructure adapter must compose with the caller's transaction; it must
not independently commit a receipt while product allocation fails. Spring
composition uses its transaction-managed connection; JDBC connection ownership
stays in infrastructure. A dedicated integration check must prove rollback from
the actual consumer orchestration. Do not expose SQL connections in domain APIs.

Exact unit equality is required for addition/subtraction. Product policy handles
fees and rounding before command creation. Database checks enforce scoped
uniqueness and amount bounds; application checks do not substitute for race-safe
constraints. Receipt/allocation can exist without a cash posting for noncash
methods. A custody transfer moves equal units between holders without creating
another customer receipt. An adopted journal must enforce balanced postings per
unit and atomic publication; account vocabulary remains product-owned.

Conservation is scoped to a declared tracked boundary, not a claim that all
customer/bank cash is modeled. Fixtures must name the counter-entry and owner:
customer cash receipt enters from an external-source account to the holder;
physical refund leaves the disbursing holder to an external-destination account;
opening custody uses an authorized opening source; approved discrepancy adjustment
uses a product-approved adjustment source/destination. These are proposed journal
roles, not a selected chart of accounts. Product allocation changes customer debt;
the custody mechanism must not maintain a second authoritative debt balance.
Demonstrate reconciliation of tracked holdings, external entries and adjustments
over the same unit/time boundary before accepting a journal implementation.

### Physical handoff and correction

Record claim and acceptance independently. Only accepted custody moves to the
receiver. Partial acceptance leaves the remainder explicitly unresolved; product
policy determines whether sender custody remains accountable, whether an
investigation is needed and who can approve an adjustment. Database success is
not proof that notes were physically received.

Corrections append linked compensating facts, reason and authorized actor. Do
not erase or mutate an original settled receipt/posting. Lock the relevant
receipt/eligible reversal amount and current custody accounts in deterministic
order; reject excess or cross-tenant reversal. This follows PostgreSQL's
[consistent lock-order guidance](https://www.postgresql.org/docs/current/explicit-locking.html#LOCKING-DEADLOCKS);
bounded retry still handles classified transaction aborts. A refund after cash has moved
uses the actual disbursing holder and separately reverses the product allocation.
Unknown physical location is an unresolved case, not an inferred balance update.

### External creation and verified intake

Persist authorized intent, immutable request fingerprint, stable SDK idempotency
key and attempt state before calling Stripe. Make the provider call outside a DB
transaction. Persist returned references after it succeeds. Timeout or DB failure
after provider success yields an uncertain operation. Retry only under verified
provider [idempotency semantics](https://docs.stripe.com/api/idempotent_requests);
after retention or ambiguous lookup, reconcile
or escalate rather than blindly create another charge. Provider availability
and exact retention behavior remain adapter-specific.

Validate signature on raw body, provider account and mapped tenant/resource;
then durably accept the event or quarantine unresolved work before acknowledgment.
Deduplicate by provider/account/event identity and detect inconsistent identity
reuse. Different event IDs can report the same business fact; effect and monetary
mutation identity must also prevent applying that fact twice without suppressing
distinct partial refunds or subsequent collections. Stripe's
[webhook guidance](https://docs.stripe.com/webhooks#event-ordering) does not
guarantee event order: bind references safely, preserve
facts and use capability-specific legal transitions or reconcile current state.
Collection, refund and dispute facts must not be flattened into a permanently
successful payment flag. Unexpected event/version is visible unsupported work,
not silent success. The producer commits the verified fact and pending effect
atomically. Later, the receiver commits its product mutation and effect deduplication
key atomically in its own transaction. These are distinct commits; product state
may lag the verified fact. A local synchronous product mutation is a separate
composition path and needs same-transaction rollback evidence before support.
Provider side effects never become part of a local DB transaction.

### Outbox delivery and reconciliation

Proposed production worker claims a bounded batch under a short transaction with
lease token, commits, executes callback outside row locks, and acknowledges only
if its lease token still owns the claim. Expiration permits retry; token fencing
prevents stale acknowledgment but cannot prevent duplicate external execution.
Receivers enforce the stable effect key. Retry limits, lease duration, timeout,
backoff and oldest-pending SLO are unknown configuration requirements; select
them from measured consumer latency and failure behavior before adoption.

Reconciliation queries aged uncertain operations and verified provider state with
bounded rate/concurrency, applies facts using the same deduplication contract and
records evidence. Unsupported/contradictory outcomes enter operator review.
Expired lease, dead-letter and inconsistent mapping must be observable; never
delete unsettled work as a recovery strategy.

## Failure, security and operations

| Component/dependency failure | Detection | Recovery / enforcement |
| --- | --- | --- |
| Product rejects authorization/policy | Structured rejection and audit for sensitive actions. | No monetary mutation; derive scope server-side. Library validates structural invariants but cannot replace application permissions. |
| Process dies during local operation | Transaction rollback or committed scoped operation result. | Retry identity returns same result. Test before/after commit and simultaneous conflicts. |
| DB slow/down/deadlock | Transaction errors, latency, pool saturation and retry count. | Fail uncommitted command; bounded whole-transaction retry with same identity for classified transient errors. No cache-based financial success. |
| Provider slow/down/unknown result | Timed attempt, uncertain state, error class and reconciliation age. | No DB lock across network. Bounded SDK transport retry and explicit reconciliation; do not infer failure means no external charge. |
| Bad/duplicate/unresolved webhook | Verification failures, inbox status, oldest unresolved age. | Reject untrusted payload; durably quarantine/retry legitimate unmatched work. Account mapping never comes from untrusted tenant metadata alone. |
| Receiver slow/down/crashes | Lease expiry, retry/dead-letter count and oldest effect age. | Outside-transaction timeout, fenced ack, stable receiver deduplication. Local product mutation uses atomic inbox/effect key. |
| Physical cash wrong/disputed | Product claim/acceptance evidence and discrepancy queue. | Authorized review/adjustment; preserve original audit. No automatic balancing entry hiding disagreement. |
| Migration or release failure | Migration/version check and predeployment validation. | Single migration authority, bounded locks, transactional DDL where supported. Prefer forward repair; never rollback by deleting audit facts. |
| Host loss / backup failure | Backup freshness and isolated restore results. | Restore product+mechanism tables consistently; pause workers and monetary intake. Reconcile external operations and independently reconstruct missing cash evidence/custody before reopening. Do not re-deliver blindly after losing deduplication history. |

Provider secrets/signing keys come from the application's secret system; never
stored in financial rows, logs or library defaults. Use hosted collection so the
module does not accept raw card data. Exact compliance responsibilities are not
established by that choice. Webhook payload size/rate bounds and retention must
be configured before exposing HTTP ingestion. Log operation/status/correlation
identities with redaction; no credentials, full payloads, unnecessary customer
data or unbounded per-operation metric labels. Product retention/privacy policy
must reconcile financial audit requirements with deletion requests.

Use existing OTEL instrumentation for attempt latency, pending age, conflict
counts, retry classes and journal discrepancies. No new queue/cache/collector
is required. Product owns alert thresholds and a runbook to inspect uncertain
operations, safely replay facts and authorize corrections.

This evaluation did not verify current backups or restore production data.
Daily dumps do not establish a zero-loss host-failure RPO. If the operator requires
a tighter RPO, propose PITR/WAL shipping in the design and its owning backup policy
before adoption; do not silently change operating standards. An isolated adoption rehearsal
must measure restore time, verify balances/links/operation identities and reconcile
provider facts from the recovery point before workers resume.

Cash has no external provider from which missing receipts/handoffs can be replayed.
Before production, select independently durable receipt/handoff evidence and a
reconstruction procedure, or explicitly accept the backup-loss window with an
authorized custody count/discrepancy process. Never infer that a lost database
receipt means the customer did not pay. Intake stays paused until affected
obligations and physical custody are reconciled. The isolated restore rehearsal
must omit an acknowledged cash receipt and handoff after the recovery point and
prove this process; local crash tests do not cover host-loss evidence recovery.

Release through existing CI artifact/provenance policy; no local publishing.
Production adoption requires versioned migrations instead of the pilot's schema
bootstrap. Inventory existing product history, reconcile totals, and assign one
writer per fact. Backfill from verified evidence and cut over under a controlled
write boundary; no indefinite dual-writing or legacy fallback path. Do not migrate
paused products. A rehearsal must prove forward recovery and compatibility with
the chosen previous application version, or specify a stop-the-world upgrade.

## Capacity: illustrative arithmetic, not measured demand

Assume 1,000 logical operations/day, 8 persisted rows/operation and 1 KiB/row
including a rough index allowance. This mixes receipts, events and effects only
for sizing; no schema/count is selected by this assumption.

- One year: 1,000 x 365 x 8 x 1 KiB = 2.78 GiB.
- Three years: 1,000 x 1,095 x 8 x 1 KiB = 8.35 GiB.
- At 10,000/day: 27.85 GiB/year and 83.54 GiB/three years.
- Average 1,000/day: 0.0116 operations/sec. Illustrative 100x peak:
  1.16 operations/sec or 9.26 row writes/sec before product writes/reads.
  At 10,000/day the same multiplier is 11.6 operations/sec. Neither is tested
  capacity; contention on one register/debt matters more than averages.

Actual index, row width, WAL, backup copies, payloads, product data and bloat may
exceed this allowance and must be measured on the selected schema. The documented
evaluation host envelope is 2 vCPU, 8 GB RAM and 25 GB SSD; the higher-volume illustration
exceeds its total disk even before other products. Three-year lower-volume data
also cannot be presumed to fit available disk. The recorded container budgets
leave little unallocated RAM; they do not establish current free capacity.
Embedded code adds no independent service allocation, but heap, connections,
worker concurrency and DB memory still consume the host budget.

Before deployment: measure available disk, PostgreSQL relation/index sizes and
growth, heap/pool use, busy-register contention and p95/p99 local commit/worker
latency at observed peak. Determine retention/archive and storage expansion from
those results. Do not claim production capacity from the current recovery tests.

## Evaluation sequence and acceptance evidence

1. Freeze representative behavior fixtures from Admit cash refund and Quesoro
   partial payment; add the owner-required delivery claim/partial acceptance
   scenario as explicitly proposed behavior. No product code changes required.
2. Compare pgledger, product-local baseline and minimum owned journal on identical
   same-transaction receipt/allocation/custody cases. Pin dependency revisions,
   inspect license, tenant enforcement, identity conflicts, amounts, locking,
   append-only correction and migration obligations before selecting one. Fixtures
   must identify receipt/refund/opening/adjustment counter-entries and their
   authorization owner, and prove that debt is not duplicated in custody balances.
3. Implement one bounded internal demo slice test-first. Prove duplicate/conflicting
   identities, cross-tenant/register rejection, concurrent partial payments,
   atomic rollback, handoff without second settlement and partial refund after
   custody moved. Reuse existing transaction infrastructure; no speculative SDK.
4. Harden the external slice with durable pre-call intent, uncertain-result
   reconciliation and outside-transaction leased delivery. Test lost response,
   crash, provider retention expiry, stale lease acknowledgment and replay after
   restore. Current synchronous lock/callback primitive does not satisfy this.
5. Measure whole maintained work and integration effort against direct code;
   prove two relevant consumers before stabilizing each public capability.
   Cross-language contract and extra provider integration require their own
   consumer evidence. Run consumer runtime/build and migration/restore rehearsals.

Current evidence: demo recovery checks establish transactional mapping/event/effect
behavior for Checkout; the cash evaluation establishes the documented receipt,
allocation/custody and rollback invariants. Neither establishes full cash accounting,
production worker recovery, real-provider end-to-end readiness, restore readiness
or capacity. Source guards are checks, not a complete
architecture proof. Do not rename/expand the current PaymentLedger merely to
imply that these proposed monetary invariants already exist.

## Design challenge

The advisor's brief-stage objections shaped this design: independent capability
adoption, negative census outcomes, physical handoff disputes, product allocation
ownership, broader ledger alternatives and total maintained-work comparison.
The draft-specific advisor identified two material gaps, addressed here:

1. Provider reconciliation cannot recover lost internal cash receipts/handoffs.
   Added independent cash evidence or explicitly accepted loss-window policy,
   paused intake, custody reconciliation and an isolated restore case losing
   acknowledged cash operations.
2. Atomic fact/effect wording conflated producer and receiver commits. The producer
   now explicitly commits fact + pending effect; the receiver separately commits
   mutation + deduplication key. A synchronous local path requires independent
   transaction-composition evidence.
3. Balanced transfers alone did not define journal conservation boundaries.
   Added explicit receipt/refund/opening/adjustment counter-entry roles and owners;
   evaluation must prove reconciliation without duplicating customer debt.

Status remains Proposed until operator acceptance.

## Unresolved operator questions

- Required offline behavior and when a collector's receipt becomes final?
- Who can accept custody, approve shortfalls and correct closed sessions/routes?
- Actual daily/peak traffic, retention, supported currencies and amount bounds?
- Required availability, latency, RPO/RTO and acceptable operational/storage budget?
- First real second consumer, cross-language requirement, OSS license and maintainer?

# ADR 0001: Embed independent monetary mechanisms in consuming applications

**Status:** Proposed. **Date:** 2026-10-11.

## Context

The Checkout pilot validates external event/reference/effect coordination. Real
portfolio needs also include internal cash approval, refund disbursement and
partial debt payments. Customer settlement, custody, subscription access and
usage credits are different concepts. A provider wrapper cannot own all their
rules; a central service introduces cross-system consistency and operating cost.

## Proposed decision

Keep one deployable application and its PostgreSQL source of truth per consumer.
Evaluate external coordination and internal receipt/custody mechanics as
independently adoptable embedded capabilities. Products own obligations,
allocations, fulfillment, authorization and drawer/route policy. First external
adapter uses injected official Stripe SDK; direct SDK access remains available.

Internal receipt/allocation/custody changes that require atomicity must share the
consumer transaction. Compare existing SQL-ledger reuse with local baseline and
minimal owned implementation before selecting a journal dependency/schema/API.
Do not add a central money service, universal billing engine or public provider
registry on the strength of the current pilot.

## Alternatives and consequences

Direct SDK/product helpers remain viable and should win if extraction fails the
whole-maintenance comparison. Embedded reuse trades repeated implementation for
schema/release/transaction-composition responsibility. Dedicated ledger/billing
platforms offer richer independent mechanisms but add a durable system and
cross-system recovery without an established requirement here.

The result provides no exactly-once external effects or physical cash guarantee.
It requires audited facts, scoped retry identities, safe reconciliation, migrations
and measured restore/capacity before production. Offline, subscriptions, accounting,
FX and cross-language packaging are not automatically included.

## Evidence and acceptance

The [cash evaluation](../cash-evaluation.md) now demonstrates same-transaction
receipt/allocation/custody and conditional concurrency checks using pinned
pgledger SQL. This supports transactional fit, not dependency selection or
production readiness. Status remains Proposed.

The 2026-10-12 extension validates immediate sale without debt, credit allocation
and sale refund as separate policies, with actual demo JPA/JDBC composition.
The full gate passes 66 tests. Exact consumer models/versions, production migration
and equivalent-behavior maintenance comparison remain open in the owning evaluation.

See [system design](../payments-system-design.md) for sources, failure contracts,
capacity assumptions, challenge responses and implementation gates. A private
cross-product record owns portfolio applicability. No artifact release or product migration
is authorized by this Proposed record. Operator acceptance and the stated
verification gates are required before treating it as adopted architecture.

Unresolved: offline finality, custody/discrepancy authority, volumes/retention,
RPO/RTO/budget, second adopter, cross-language needs and license/maintainer.

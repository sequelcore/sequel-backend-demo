# Internal cash evaluation

**Status:** Executable demo evaluation, extended 2026-10-12. Not a published cash API,
production migration or replacement for product authorization/settlement rules.

This validates the same-database internal slice of the
[Proposed system design](payments-system-design.md), independently from the
[external Checkout module](../payments/README.md). The demo owns debt allocation;
pgledger owns account transfers/balances. No provider session or webhook is
invented for cash.

## Consumer and ownership

[CashCollectionService](../app/src/main/java/com/sequel/demo/cash/application/services/CashCollectionService.java)
owns the product transaction boundary using Spring TransactionOperations.
Its methods distinguish collectSale, payCredit, refundSale, refundCreditPayment
and handoff. Sale collection/refund do not invoke credit allocation.
[CashCommands](../app/src/main/java/com/sequel/demo/cash/domain/CashCommands.java)
distinguishes CashReceipt with an opaque product reference, product CreditPayment,
handoff and refund, with positive integer minor units, ISO currency and explicit
tenant/actor/resource identities. CashBook owns recordReceipt/handoff/refund only;
it contains no debt-table access or credit-allocation policy. CashBook remains
a transaction-composition seam being evaluated, not an extracted public contract.

[CashAllocations](../app/src/main/java/com/sequel/demo/cash/domain/CashAllocations.java)
is product-owned. Its [JDBC adapter](../app/src/main/java/com/sequel/demo/cash/infrastructure/persistence/PostgresCashAllocations.java)
applies the demo's debt/allocation rules in the caller's transaction. Core
receipts refer to product resources without a foreign key to demo debt; a
separate product allocation row links a credit receipt to the debt. The existing
fixed original/remaining rule is still demo policy, not a shared credit model.

This separation changes the experimental commands/schema on a fresh database;
there is no backward-compatibility path or upgrade migration for a prior pilot
database. Do not run the initializer against an existing installation.

[PostgresCashBook](../app/src/main/java/com/sequel/demo/cash/infrastructure/persistence/PostgresCashBook.java)
joins that managed transaction through JdbcTemplate. It rejects calls without
an active transaction bound to its own DataSource and a non-autocommit connection.
A transaction for another DataSource is insufficient. The application and adapter
must receive the same managed DataSource identity. The evaluation now exercises
both JdbcTransactionManager and JpaTransactionManager with Hibernate, including
a mismatched JPA DataSource rejection.

The explicit schema initializer is for a fresh isolated database. It loads the
unmodified [pinned pgledger SQL and retained licenses](../app/src/main/resources/db/cash/pgledger/README.md)
and the [demo-owned tables](../app/src/main/resources/db/cash/schema.sql).
The selected revision is `d591b7693a89ddcdb527c2e59f4f702983235f69` (MIT),
including upstream's BSD-3-Clause identifier helpers. No runtime network download,
new service, queue or datastore is required.

The demo stores tenant-scoped holder/account mappings, product debt, command
identity/audit and receipts. pgledger is not tenant-aware; the adapter restricts
both sides to mapped tenant/currency accounts. Database credentials and direct
SQL access remain trusted infrastructure, not a separately secured ledger API.
The external counter-entry account tracks cash entering/leaving the modeled
custody boundary; it is not another authoritative customer-debt balance.

## Validated journey

The fixture uses MXN minor units: 30,000 = MXN 300.00. Custody holders begin at
zero; the external counter-entry account permits a negative balance, internal
holders do not.

| Operation | Product debt | Collector custody | Drawer custody | External counter-entry |
| --- | ---: | ---: | ---: | ---: |
| Initial obligation | 30,000 | 0 | 0 | 0 |
| Receipt of 10,000 | 20,000 | 10,000 | 0 | -10,000 |
| Claim 10,000, accept 9,000 into drawer | 20,000 | 1,000 | 9,000 | -10,000 |
| Refund 3,000 from drawer | 23,000 | 1,000 | 6,000 | -7,000 |

Only the receipt settles customer debt. The handoff moves accepted custody;
claimed minus accepted remains recorded and under sender custody. The refund
uses the actual disbursing holder, limits cumulative refunds to the receipt,
reopens only the refunded allocation and appends another transfer. Original
transfer records remain unchanged. The receipt's refunded total is a mutable
projection protected by a conditional update, not replacement of its audit facts.

The handoff command records an already-authorized claim and acceptance together.
It does not implement separate pending-claim/receiver-acceptance interactions,
independently authenticated actors, discrepancy approval or physical receipt
verification. Those are product-policy requirements before real adoption.

## Verification and failure evidence

Run from the repository root with Docker running:

```bash
gradlew.bat :app:test --tests "*CashCollectionIntegrationTest" --no-daemon
gradlew.bat :app:test --tests "*CashJpaCompositionIntegrationTest" --no-daemon
gradlew.bat check --no-daemon
```

On Unix use `./gradlew`. The
[integration test](../app/src/test/java/com/sequel/demo/cash/infrastructure/persistence/CashCollectionIntegrationTest.java)
uses PostgreSQL 16 Testcontainers, real Spring transactions and the actual
pgledger functions. No owned business/persistence behavior is mocked.

Covered invariants:

- Same identity/content replays each operation without another allocation or
  transfer; changed amount, kind, holder or handoff claim conflicts.
- Eight simultaneous identical receipts commit one result. Eight distinct
  payments of 6,000 against debt 30,000 commit five and reject three.
- Two simultaneous refunds of 6,000 against one receipt of 10,000 commit one;
  conditional receipt/debt updates serialize the decision.
- Outer product rollback removes the receipt, operation identity, debt delta
  and ledger transfer together. The same identity can subsequently succeed.
- A wrong DataSource transaction is rejected, even for another DataSource
  pointing at the same database. This test first failed against the initial
  active-transaction-only guard and then passed with resource/connection checks.
- Foreign-tenant or wrong-currency holders, missing obligations/counter-entry
  accounts, invalid commands and excess allocation/refund are rejected.
- Insufficient current drawer custody rolls back both refund progress and debt
  changes. After custody is moved to that drawer, the same refund identity succeeds.
- An excessive custody handoff rolls back its operation and transfer; no partial
  audit fact or negative internal balance remains.

Receipt, handoff and refund cases each failed for missing behavior before their
implementation, then passed. No existing assertions were weakened. The full
repository gate includes the existing Checkout/registry suites, explicit imports,
warnings as errors, the 80% coverage gates and dependency guards. The guard also
rejects SQL/provider/adapter dependencies in cash domain/application and Spring
dependencies in domain code.

Validation on 2026-10-11: `gradlew.bat check --no-daemon` passed with 54 tests,
including 16 cash integration cases, zero failures/skips and both coverage gates.
`gradlew.bat bootJar --no-daemon`, `docker compose config --quiet` and
`docker build --tag sequel-backend-demo:cash-evaluation .` passed. The packaged
JAR contains the SQL snapshot and both dependency licenses. An isolated container
smoke returned the two registry seed rows and confirmed no automatic cash schema
creation. The smoke's temporary containers/network were removed afterward.

## Three consumer scenarios and JPA/JDBC composition

The extended 2026-10-12 `gradlew.bat check --no-daemon` passed with 66 tests,
zero failures/skips and both coverage gates. There are 19 JDBC cash cases and
9 JPA/JDBC composition cases. Existing assertion oracles were preserved when
credit-specific call sites were renamed; no compatibility methods were retained.
The new independent-sale case first failed for absent behavior, then passed.
`gradlew.bat checkPaymentBoundaries :app:bootJar --no-daemon`, Docker Compose
validation and `docker build --tag sequel-backend-demo:cash-composition .` also
passed. The production JAR excludes test-only Hibernate/spring-orm libraries.

The [composition tests](../app/src/test/java/com/sequel/demo/cash/infrastructure/persistence/CashJpaCompositionIntegrationTest.java)
use representative product entities, actual Hibernate/JpaTransactionManager,
JdbcTemplate and PostgreSQL 16. ORM dependencies are test-only. They do not import
private product entities or establish compatibility with every consumer version.
Resolved Hibernate is 6.6.49.Final under the demo's Boot 3.5.14 dependency management.

| Scenario | Monetary mechanism | Product policy / observed result |
| --- | --- | --- |
| Immediate non-credit sale | Record receipt linked to sale reference. | JPA sale becomes PAID; no credit allocation. A JDBC case deletes all debt rows first and still succeeds. |
| Partial credit payment | Record receipt linked to credit reference. | Product JPA balance falls from 30,000 to 20,000; allocation commits with cash 10,000. Replay does not allocate again. |
| Sale refund from execution drawer | Append cash refund from current drawer after handoff. | Product JPA sale becomes REFUNDED; unrelated credit remains 30,000. No invented credit allocation. |

The tests compare PostgreSQL transaction IDs through JPA and JDBC in the same
unit of work. They prove rollback after explicit JPA flush for sale completion
and credit allocation, rejection after a monetary receipt has already been written,
and rollback of drawer disbursement when product sale reversal fails. The rejected
operation identity remains retryable. A JPA manager configured with another
DataSource is rejected even after a product entity flush; no partial write remains.

This follows the same-DataSource composition supported by
[Spring's JpaTransactionManager contract](https://docs.spring.io/spring-framework/docs/6.2.x/javadoc-api/org/springframework/orm/jpa/JpaTransactionManager.html),
with the Hibernate vendor dialect. It does not use nested/savepoint transactions
or claim atomicity across different databases. Native product authorization,
case/credit eligibility and schemas are not executed by these representative fixtures.

The dependency guard now rejects CreditPayment/CashAllocations/debt-table
references inside PostgresCashBook. An isolated scratch-project negative probe
confirmed that reintroducing debt-table access fails the guard.
Another integration case renames the product credit tables out of the adapter's
reach and records/refunds cash through CashBook without any allocation collaborator.
Thus a cash-only consumer need not adopt the demo's combined CashCollectionService.

## Result and remaining gates

The candidate demonstrates transactional fit: pgledger transfers can commit or
roll back together with product allocation, and the custody/debt dimensions need
not share one balance model. This supports the Proposed embedded direction.
It does not select pgledger for production or prove that shared extraction reduces
total maintenance compared with equivalent competent direct implementation.

Consumer authorization, closing/route rules, zero-accepted or pending handoffs,
opening/adjustment policy, receipt evidence retention, offline operation,
versioned migration, host-loss cash reconstruction, restore drills, performance
and a second real adopter remain unvalidated. A process rollback test cannot
recover acknowledged cash facts lost after a backup recovery point. The external
pilot still needs durable pre-call intent, reconciliation and a bounded leased
worker. No public cash endpoint or automatic cash schema bootstrap is registered.

Keep this implementation product-local until the comparison/adoption gates pass.
Do not copy its fixed debt-refund policy into Admit or Quesoro: their allocation,
refund eligibility and custody/session authority remain with those products.

The 2026-10-12 native consumer review established that sale refunds need not
reopen debt and credit allocation alone does not establish physical cash custody.
The subsequent contract experiment now separates those rules and proves demo
JPA/JDBC composition. Real-product integration, exact runtime compatibility and
equivalent-behavior maintenance comparison remain gates before extraction.
Private consumer source evidence and native check results remain in the portfolio assessment.

The consumer review also includes non-credit sales: completing an immediate sale
does not require creating a customer credit balance. The receipt contract
now supports this case independently from the demo's partial-debt case.

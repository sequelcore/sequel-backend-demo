# Embedded payments module

Experimental Java 21 dependency used by the backend demo. The contract and use
cases are provider-neutral; the first adapter uses the injected official Stripe
SDK. PostgreSQL owns local reference mapping, processed events and pending
fulfillment effects. No artifact has been published.

The intended cross-project scope also includes internally confirmed payments
and cash operations in counter/delivery workflows. This implementation covers
the external Checkout slice. Its PaymentLedger coordinates references/events/
effects; it does not yet record monetary movements or custody balances. The
next contract evaluation must include internal cash receipt and transfer cases
without requiring a provider session or webhook. Product rules for drawer
closing, route settlement and credit allocation remain with their applications.

The [Proposed system design](../docs/payments-system-design.md) and
[ADR 0001](../docs/decisions/0001-embedded-monetary-capabilities.md) evaluate
independent external coordination and internal receipt/custody mechanisms.
They describe required production behavior beyond this experimental API.

The consumer API is `Payments.checkout`, `Payments.webhook` and
`Payments.deliverOne`. `CheckoutRequest` contains an application-authorized
tenant, operation, price and redirect URLs. The receiver keeps its business
rules and must deduplicate by `Effect.key()`.

```java
var ledger = new PostgresPaymentStore(dataSource);
ledger.initializeSchema();
var gateway = new StripeCheckoutGateway(stripeClient, webhookSecret, merchantAccountId);
var payments = new Payments(gateway, ledger);
var checkout = payments.checkout(request);
var result = payments.webhook(rawBody, signatureHeader);
```

The schema initializer is explicit bootstrap for a fresh database. It is not an
upgrade mechanism for existing installations. It owns `payment_mapping`,
`processed_event` and `pending_effect`; production migration/versioning remains
required before adoption. The application supplies its managed DataSource.

Checkout is one-time, single-item and scoped to the merchant represented by the
injected client. Connect routing, subscriptions and invoices are not supported.
The client remains available to the application for other SDK operations. Do
not independently mutate library-managed state without a reconciliation policy.

Checkout creation uses a stable tenant/payment operation key as the Stripe
idempotency key. The response can have no PaymentIntent yet. A verified Checkout
event attaches its PaymentIntent to the existing mapping atomically; conflicting
bindings are rejected. Events arriving before registration return UNRESOLVED.
An HTTP consumer must retry or persist unresolved work instead of blindly
acknowledging it. This module does not provide an HTTP controller.

If Stripe creation succeeds before local registration fails, retrying the same
authorized request can recover within Stripe's idempotency retention window.
There is no unlimited-time recovery promise: persisted create-operation intent,
provider lookup and missed-webhook reconciliation remain required work. Never
retry financial operations indefinitely after that window without reconciling.

Delivery is at least once. The current synchronous primitive holds a row lock
during a short receiver call; slow remote delivery needs a separate bounded
worker design. Success before acknowledgment can execute the effect again
after a crash. No scheduler, lease worker or exactly-once external guarantee
is provided.

Run `gradlew.bat check` at the repository root (`./gradlew check` on Unix).
The module's 80% coverage gate combines its tests with the demo consumer tests.
Source guards reject Stripe, SQL and adapter references in domain/application
code; all Java compilation treats warnings as errors. Integration tests use
PostgreSQL 16 and a local HTTP server for the official SDK, without real payments.

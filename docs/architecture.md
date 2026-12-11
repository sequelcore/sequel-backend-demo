# Architecture

Sequel Backend Demo is a small modular monolith. Its HTTP domain is `registry`;
the programmatic cash evaluation is a separate consumer context. It uses the
same package boundaries expected in larger Sequel product backends.

## Bounded Context

The [internal cash evaluation](cash-evaluation.md) is a separate, programmatic
consumer context under `com.sequel.demo.cash`. It owns demo debt allocation and
transaction composition; pgledger supplies custody transfers in that transaction.
It does not extend the Checkout coordinator or introduce another runtime service.

The registry owns public Sequel ecosystem components.

| Concept | Name |
| --- | --- |
| Context | `registry` |
| Aggregate | `Block` |
| Table | `sequel_blocks` |
| API | `/api/v1/blocks` |

Seed data includes Mortar and Vigil as registry rows. Mortar is the published
Sequel library used by registry code; the local payments module has its own
programmatic consumer described below.

## Package Structure

```text
com.sequel.demo.registry/
├── domain/
│   ├── entities/          # Pure domain model
│   ├── valueobjects/      # Immutable validation types
│   └── repositories/      # Interfaces only
├── application/
│   ├── dto/               # Application commands and responses
│   └── services/          # Use cases
├── infrastructure/
│   └── persistence/
│       ├── configuration/ # Mortar JDBC wiring
│       ├── entities/      # Mortar table models
│       └── repositories/  # Mortar adapters
└── presentation/          # REST controller and HTTP request DTOs
```

`shared.presentation` contains reusable HTTP error response handling.

## Dependency Rules

- Domain imports only Java and domain-owned types.
- Domain repository interfaces live in `registry.domain.repositories`.
- Application services depend on domain repositories, entities, and value
  objects.
- Presentation depends on application services and DTOs.
- Infrastructure depends inward on domain contracts.
- Mortar, JDBC, SQL table metadata, and generated `Q*` metamodels are kept under
  `registry.infrastructure.persistence`.

## Mortar Capabilities

`MortarBlockRepository` preserves every behavior demonstrated by the original
demo:

- generated `findAll`;
- generated `findById`;
- DSL predicate/projection read for active blocks;
- scalar `count`;
- scalar `exists`;
- `INSERT ... RETURNING`;
- row-count `UPDATE`;
- row-count `DELETE`.

SQL assertions live in
`MortarBlockRepositorySqlTest`, which is the adapter boundary. Application and
presentation tests assert behavior without importing Mortar.

## HTTP API

```text
GET    /api/v1/blocks
GET    /api/v1/blocks/{id}
GET    /api/v1/blocks/{id}/active
GET    /api/v1/blocks/active/count
GET    /api/v1/blocks/{id}/active/exists
POST   /api/v1/blocks
PATCH  /api/v1/blocks/{id}/deactivate
DELETE /api/v1/blocks/{id}
```

Request DTOs stay in presentation. Response DTOs stay in application. `Block`
responses expose `id`, `name`, and `active` so public reads show the same state
used by filters, scalar reads, and mutations. Domain entities are never
serialized directly by controllers.

## Runtime

Docker Compose starts PostgreSQL 16 and the Spring Boot app. `schema.sql` creates
`sequel_blocks`, and `data.sql` seeds Mortar and Vigil. Testcontainers verifies
the same PostgreSQL behavior in integration tests.

## Embedded Payments Consumer

The registry remains the public HTTP context. The application also depends on
`:payments`, an experimental Java library with neutral domain/application
packages and concrete Stripe/PostgreSQL adapters. `CheckoutService` is a
programmatic application consumer; no payment controller is registered.

The application owns price, authorized tenant identity, redirects and receiver
business rules. The library owns reference/event/effect coordination. Stripe
integration uses the injected official client; PostgreSQL integration accepts
the application-managed DataSource. Domain and application packages in the
library import no Stripe, SQL or concrete adapter types, enforced by check.

Creation returns a hosted session and stores its reference before return to the
consumer. A later verified Checkout event can attach PaymentIntent atomically.
Account-scoped uniqueness rejects conflicting links. Processed events and a
pending effect commit together. The stable effect key supports receiver-side
idempotency after success-before-acknowledgment crashes.

The old test-only value, Stripe adapter and database fixture were promoted into
the library rather than retained as duplicate implementations. Receiver and
crash drivers remain test-only; child processes load the module implementation.
Integration tests exercise official SDK HTTP serialization against a local
server and real PostgreSQL 16, including delayed and conflicting events.

See payments/README.md for fresh-schema initialization, synchronous-delivery
limits, retry retention limits and remaining production work. No public API
compatibility or multi-provider release guarantee has been made.

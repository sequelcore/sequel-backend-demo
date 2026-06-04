# Architecture

Sequel Backend Demo is a small modular monolith with one bounded context:
`registry`. It is intentionally small, but it uses the same package boundaries
expected in larger Sequel product backends.

## Bounded Context

The registry owns public Sequel ecosystem components.

| Concept | Name |
| --- | --- |
| Context | `registry` |
| Aggregate | `Block` |
| Table | `sequel_blocks` |
| API | `/api/v1/blocks` |

Seed data includes Mortar and Vigil as registry rows. Mortar is the only Sequel
library used by runtime code.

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

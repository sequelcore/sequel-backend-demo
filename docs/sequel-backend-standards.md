# Sequel Backend Standards

This document captures the public backend standard demonstrated by
`sequel-backend-demo`. It is derived from common patterns used across Sequel Java
backends and expressed here without relying on non-public repository
instructions.

## Runtime Stack

- Java 21.
- Spring Boot 3.5 or newer.
- PostgreSQL 16 or newer.
- Gradle Kotlin DSL.
- Docker Compose for local runtime.
- JUnit 5, Mockito, and Testcontainers for tests.
- JaCoCo with at least 80% coverage.
- Explicit imports only.

## Package Structure

Each bounded context owns its own layers:

```text
com.sequel.<app>.<context>/
├── domain/
│   ├── entities/
│   ├── valueobjects/
│   └── repositories/
├── application/
│   ├── dto/
│   └── services/
├── infrastructure/
│   └── persistence/
│       ├── entities/
│       └── repositories/
└── presentation/
```

Add subpackages only when they contain real code. Do not create empty folders to
make the tree look complete.

## Dependency Rules

- Domain code imports no Spring, web, JDBC, Mortar, database, or framework
  classes.
- Domain repository interfaces are ports. They do not know the storage
  technology.
- Application services use domain entities, value objects, repositories, and
  application DTOs.
- Application code does not import persistence tools such as Mortar, JDBC, or
  PostgreSQL classes.
- Presentation owns HTTP request mapping and boundary validation.
- Infrastructure implements domain ports and may depend on framework or storage
  libraries.
- Generated persistence metamodels stay in infrastructure.

## Bounded Context Conventions

- Name contexts by business capability, not technical mechanism.
- Keep aggregate lifecycle ownership inside one context.
- Use domain vocabulary in public APIs when it is stable and meaningful.
- Do not introduce cross-context calls in a demo or reference implementation
  without a real use case.

## Layer Responsibilities

Domain:

- Entities and value objects.
- Business invariants.
- Repository interfaces.
- No serialization, HTTP, SQL, or framework annotations.

Application:

- Use cases.
- Application commands and responses.
- Mapping from domain model to response DTOs.
- Transactional orchestration when needed.

Infrastructure:

- Database table models.
- Persistence adapters.
- Query construction and execution.
- Database-specific configuration.

Presentation:

- REST controllers.
- HTTP request DTOs.
- Status codes and location headers.
- Boundary validation before application calls.

Shared:

- Cross-cutting code used by multiple contexts.
- Keep shared packages small and concrete.

## Mortar Persistence Rules

- Use Mortar only in infrastructure persistence.
- Keep Mortar-annotated table models separate from domain entities.
- Prefer names such as `BlockRow` or `BlockTable` for persistence models when a
  domain aggregate with the same concept exists.
- Keep generated `Q*` metamodel usage in persistence adapters and adapter tests.
- Assert SQL at the adapter boundary with Mortar test tooling.
- Do not expose generated reads, scalar queries, or mutation mechanics through
  controllers or application DTOs.

## API Rules

- Version APIs under `/api/v1`.
- Controllers return response DTOs, not domain entities.
- POST responses include a `Location` header for the created resource.
- Use `404` for missing resources.
- Use `400` for invalid request bodies or invalid boundary values.
- Do not add compatibility routes when replacing a demo API.

## Validation And Errors

- Validate at boundaries before calling application services.
- Validate again in value objects and commands where invariants matter.
- Fail fast with clear messages.
- Return stable JSON error bodies for request validation failures.
- Do not catch exceptions just to hide programming errors.

## Docker And Testcontainers

- Docker Compose must run the application and PostgreSQL together.
- SQL initialization must be deterministic and safe to re-run.
- Integration tests should use PostgreSQL Testcontainers instead of substituting
  an in-memory database.
- Runtime smoke instructions must include app startup, endpoint checks, and
  teardown.

## Quality Gates

Run these before claiming completion:

```bash
gradlew.bat check --no-daemon
```

When Mortar metadata or snapshots are part of the change, also run:

```bash
mortar snapshot check --file mortar.sql.snap.json
mortar report --metadata-file app\build\classes\java\main\META-INF\mortar\entities.json
```

For Docker-facing changes, also run:

```bash
docker compose config
docker build --tag sequel-backend-demo:local .
docker compose up --build -d
docker compose down
```

## Public Documentation

Public repositories must explain:

- what the application demonstrates;
- what is intentionally out of scope;
- the runtime stack;
- package and dependency rules;
- how to run and verify locally;
- how persistence tooling is configured;
- where to inspect representative code and tests.

Avoid local machine paths, non-public workflow instructions, speculative roadmap
wording, and stale migration notes.

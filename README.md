# Sequel Backend Demo

Sequel Backend Demo is the public Java backend reference implementation for
Sequel projects. It shows a small, production-shaped Spring Boot service using
DDD, Clean Architecture, PostgreSQL, Docker, Testcontainers, and Mortar.

The demo domain is the Sequel ecosystem registry. A `Block` is a public Sequel
component such as Mortar or Vigil. Mortar is the published Sequel library used
by the registry. The local payments module provides the experimental pilot;
Vigil appears only as seed data.

## Scope

- Java 21.
- Spring Boot 3.5.x.
- PostgreSQL 16 through Docker Compose and Testcontainers.
- Gradle Kotlin DSL.
- Mortar Java artifacts from Maven Central.
- Mortar CLI and LSP from crates.io.
- Clean Architecture package boundaries.
- HTTP endpoints for generated reads, DSL reads, scalar reads, and mutations.
- SQL assertions for generated reads, DSL reads, scalar reads, row-count
  mutations, and PostgreSQL `RETURNING`.

Vigil and other Sequel libraries are intentionally out of scope until this demo
has a clear authentication slice.

## Embedded Payments Pilot

The local [payments module](payments/README.md) is a Java dependency consumed by
`app`. Its contract is provider-neutral, with an official Stripe SDK adapter
and PostgreSQL reference/event/effect persistence. The application owns its
price, authorized identity and fulfillment rules.

Inspect `app/src/main/java/com/sequel/demo/payments/application/services/CheckoutService.java`
for the programmatic consumer. The pilot creates one-time hosted Checkout,
registers the session even when PaymentIntent is not available yet, verifies
webhooks and links the resulting PaymentIntent atomically before fulfillment.
The same injected StripeClient can be used directly for uncovered capabilities.

Run the consumer and quality gates:

```bash
gradlew.bat :app:test --tests "*PaymentRecoveryIntegrationTest"
gradlew.bat check --no-daemon
```

On Linux/macOS, use `./gradlew`. Docker must be running. Tests use PostgreSQL 16,
synthetic signed events and a local HTTP server for real SDK request handling;
no Stripe account or real payment is required. The public application still
serves the registry API. No unauthenticated Checkout endpoint or scheduler is
registered; programmatic callers must supply authorized identity.

`check` enforces explicit imports, compiler warnings as errors, independent
application/module coverage thresholds of 80%, and source dependency guards
for the neutral payment contract/use cases. The module gate includes execution
from its unit tests and the actual demo consumer. Recovery tests run the module
implementation, not a duplicate persistence fixture.

The module is experimental and unpublished. Fresh-schema bootstrap, synchronous
short effect delivery, unresolved-event handling and provider retry limits are
described in [its contract](payments/README.md). Production migrations, a bounded
remote worker, missed-event reconciliation and a second provider remain open.

The [Proposed system design](docs/payments-system-design.md) and
[ADR 0001](docs/decisions/0001-embedded-monetary-capabilities.md) evaluate
external coordination and internal receipt/custody as separate capabilities.
They describe required behavior beyond this Checkout implementation.

## Internal Cash Evaluation

The [cash evaluation](docs/cash-evaluation.md) exercises an application-owned
receipt, partial debt allocation, partial custody handoff and refund from the
current drawer. It uses a pinned pgledger SQL snapshot in the same PostgreSQL
transaction, independently from the external payments module. Replays, conflicts,
concurrency, tenant/currency scope and rollback are integration-tested.

Cash facts are independent from product credit allocation. The evaluation also
proves non-credit sale collection and sale refund without debt, plus shared
JPA/JDBC commit and rollback using representative product entities.

```bash
gradlew.bat :app:test --tests "*CashCollectionIntegrationTest" --no-daemon
gradlew.bat :app:test --tests "*CashJpaCompositionIntegrationTest" --no-daemon
```

This is a programmatic evaluation, with no public cash endpoint or automatic
cash schema bootstrap. Product authorization, settlement policy and production
migration/recovery gates remain required. Dependency licenses are retained with
the snapshot and identified in [NOTICE](NOTICE).

## Install Tooling

```bash
cargo install sequel-mortar-cli --version 0.1.0
cargo install sequel-mortar-lsp --version 0.1.0
code --install-extension sequelcore.mortar-vscode --pre-release
```

The VS Code extension is a lightweight client. It does not bundle the Rust
executables; keep `mortar` and `mortar-lsp` on `PATH`, or configure their paths
in VS Code.

## Run With Docker

Docker Desktop must be running.

```bash
docker compose up --build
```

The backend is available at `http://localhost:8080`. PostgreSQL is exposed on
`localhost:54328` by default.

Block responses include `id`, `name`, and `active` so read endpoints expose the
same lifecycle state used by active filters, scalar reads, and mutations.

Useful calls:

```bash
curl http://localhost:8080/api/v1/blocks
curl http://localhost:8080/api/v1/blocks/1
curl http://localhost:8080/api/v1/blocks/1/active
curl http://localhost:8080/api/v1/blocks/active/count
curl http://localhost:8080/api/v1/blocks/1/active/exists
curl http://localhost:8080/api/v1/blocks/2/active/exists
curl -X POST http://localhost:8080/api/v1/blocks -H "Content-Type: application/json" -d "{\"id\":3,\"name\":\"Anvil\",\"active\":true}"
curl -X PATCH http://localhost:8080/api/v1/blocks/3/deactivate
curl -X DELETE http://localhost:8080/api/v1/blocks/3
```

Stop the demo with:

```bash
docker compose down
```

## Verify

```bash
gradlew.bat check --no-daemon
mortar snapshot check --file mortar.sql.snap.json
mortar report --metadata-file app\build\classes\java\main\META-INF\mortar\entities.json
docker compose config
docker build --tag sequel-backend-demo:local .
```

The build compiles the application, runs the Mortar annotation processor,
generates `Q*` metamodels, verifies SQL rendering, and runs PostgreSQL
integration tests through Testcontainers.

The repository also includes `mortar.sql.snap.json` for generated `findById` and
`findAll` read facades so Mortar editor tooling has snapshot evidence available
after the first build.

## What To Inspect

Start with:

- `app/src/main/java/com/sequel/demo/registry/domain/entities/Block.java`
- `app/src/main/java/com/sequel/demo/registry/domain/repositories/BlockRepository.java`
- `app/src/main/java/com/sequel/demo/registry/application/services/BlockService.java`
- `app/src/main/java/com/sequel/demo/registry/presentation/BlockController.java`
- `app/src/main/java/com/sequel/demo/registry/infrastructure/persistence/entities/BlockRow.java`
- `app/src/main/java/com/sequel/demo/registry/infrastructure/persistence/repositories/MortarBlockRepository.java`
- `app/src/test/java/com/sequel/demo/registry/infrastructure/persistence/repositories/MortarBlockRepositorySqlTest.java`
- `app/src/test/java/com/sequel/demo/registry/presentation/BlockControllerIntegrationTest.java`

In VS Code, open `MortarBlockRepository.java` and inspect generated-read calls
such as:

```java
BLOCK_ROW.read(renderer).findById(id.value())
```

Mortar editor tooling should provide SQL visibility for supported generated
read calls when generated metadata and snapshots are present.

## Architecture

```text
com.sequel.demo/
├── SequelBackendDemoApplication.java
├── registry/
│   ├── domain/
│   │   ├── entities/
│   │   ├── valueobjects/
│   │   └── repositories/
│   ├── application/
│   │   ├── dto/
│   │   └── services/
│   ├── infrastructure/
│   │   └── persistence/
│   │       ├── configuration/
│   │       ├── entities/
│   │       └── repositories/
│   └── presentation/
└── shared/
    └── presentation/
```

Domain code imports no Spring, JDBC, Mortar, PostgreSQL, or web classes.
Application code imports no Mortar, JDBC, or PostgreSQL classes. Mortar usage is
kept under `registry.infrastructure.persistence`.

See `docs/architecture.md` for the implementation architecture and
`docs/sequel-backend-standards.md` for the public backend standard.

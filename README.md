# Sequel Backend Demo

Sequel Backend Demo is a public Spring Boot backend that demonstrates Sequel
libraries in realistic backend code. The first version uses Mortar only.

Mortar is Java-first, refactor-safe, SQL-transparent query authoring for
Spring and PostgreSQL. This demo consumes Mortar from published Maven Central
artifacts and uses the published Rust CLI/LSP tooling.

## Scope

- Java 21.
- Spring Boot 3.5.x.
- PostgreSQL 16 through Docker Compose and Testcontainers.
- Mortar Java artifacts from Maven Central.
- Mortar CLI and LSP from crates.io.
- VS Code extension `sequelcore.mortar-vscode`.
- Clean Architecture placement: Mortar stays in PostgreSQL adapters.
- HTTP endpoints for generated reads, DSL reads, scalar reads, and mutations.
- SQL assertions for generated reads, DSL reads, scalar reads, mutations, and
  PostgreSQL `RETURNING`.

Vigil and other Sequel libraries are intentionally out of scope until they are
release-ready for this demo.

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

Useful calls:

```bash
curl http://localhost:8080/api/clients
curl http://localhost:8080/api/clients/7
curl http://localhost:8080/api/clients/7/active
curl http://localhost:8080/api/clients/active/count
curl http://localhost:8080/api/clients/7/active/exists
curl -X POST http://localhost:8080/api/clients -H "Content-Type: application/json" -d "{\"id\":9,\"name\":\"Lin\",\"active\":true}"
curl -X PATCH http://localhost:8080/api/clients/9/deactivate
curl -X DELETE http://localhost:8080/api/clients/9
```

Stop the demo with:

```bash
docker compose down
```

## Verify

```bash
gradlew.bat check --no-daemon
```

The build compiles the application, runs the Mortar annotation processor,
generates `Q*` metamodels, verifies SQL rendering, and runs a PostgreSQL
integration tests through Testcontainers.

The repository also includes `mortar.sql.snap.json` for the generated
`findById` and `findAll` read facades so the Mortar VS Code extension has
snapshot evidence available after the first build.

## What To Inspect

Start with:

- `app/src/main/java/dev/sequel/demo/backend/clients/ClientSummary.java`
- `app/src/main/java/dev/sequel/demo/backend/clients/ClientDirectory.java`
- `app/src/main/java/dev/sequel/demo/backend/clients/http/ClientController.java`
- `app/src/main/java/dev/sequel/demo/backend/clients/postgres/PostgresClientRepository.java`
- `app/src/test/java/dev/sequel/demo/backend/clients/postgres/PostgresClientRepositorySqlTest.java`
- `app/src/test/java/dev/sequel/demo/backend/clients/postgres/PostgresClientRepositoryIntegrationTest.java`
- `app/src/test/java/dev/sequel/demo/backend/clients/http/ClientControllerIntegrationTest.java`

In VS Code, open `PostgresClientRepository.java` and inspect generated-read
calls such as:

```java
CLIENT.read(renderer).findById(id)
```

Mortar editor tooling should provide SQL visibility for supported generated
read calls when generated metadata and snapshots are present.

## Architecture

```text
clients/
  ClientSummary.java          Application-facing DTO.
  ClientReader.java           Application port.
  ClientWriter.java           Application port.
  ClientDirectory.java        Application service.

clients/http/
  ClientController.java       HTTP adapter using the application service.
  ClientRequest.java          HTTP create request.

clients/postgres/
  Client.java                 Mortar-annotated table model.
  PostgresMortarConfiguration.java
                              PostgreSQL adapter wiring for Mortar JDBC.
  PostgresClientRepository.java
                              PostgreSQL adapter using Mortar.
```

Domain/application code does not import Mortar, JDBC, PostgreSQL, or Spring
persistence types. HTTP owns request/response translation. The PostgreSQL
adapter owns query construction, SQL assertions, and database execution.

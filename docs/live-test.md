# Live Test

Run from the repository root:

```bash
cargo install sequel-mortar-cli --version 0.1.0
cargo install sequel-mortar-lsp --version 0.1.0
code --install-extension sequelcore.mortar-vscode --pre-release
gradlew.bat check --no-daemon
docker compose up --build
```

The build creates Mortar metadata under `app/build/classes/java/main/META-INF`.
The repository root includes `mortar.sql.snap.json`, which gives the VS Code
extension SQL evidence for generated `findById` and `findAll` calls.

The Docker runtime exposes the backend at `http://localhost:8080`:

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

Open the repository in VS Code:

```bash
code .
```

Inspect:

- `PostgresClientRepository.findById`
- `PostgresClientRepository.findAll`
- `PostgresClientRepository.findActiveById`
- `PostgresClientRepository.countActive`
- `PostgresClientRepository.existsActive`
- `PostgresClientRepository.create`
- `PostgresClientRepository.deactivate`
- `PostgresClientRepository.delete`

The CLI command `mortar --help` should print available commands. `mortar-lsp`
is a stdio language server, so it is expected to be started by VS Code rather
than used as an interactive command.

Stop the Docker runtime with:

```bash
docker compose down
```

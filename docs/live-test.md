# Live Test

Run from the repository root:

```bash
cargo install sequel-mortar-cli --version 0.1.0
cargo install sequel-mortar-lsp --version 0.1.0
code --install-extension sequelcore.mortar-vscode --pre-release
gradlew.bat check --no-daemon
mortar snapshot check --file mortar.sql.snap.json
mortar report --metadata-file app\build\classes\java\main\META-INF\mortar\entities.json
docker compose up --build
```

The build creates Mortar metadata under `app/build/classes/java/main/META-INF`.
The repository root includes `mortar.sql.snap.json`, which gives the VS Code
extension SQL evidence for generated `findById` and `findAll` calls.

The Docker runtime exposes the backend at `http://localhost:8080`:

```bash
curl -i http://localhost:8080/api/v1/blocks
curl -i http://localhost:8080/api/v1/blocks/1
curl -i http://localhost:8080/api/v1/blocks/1/active
curl -i http://localhost:8080/api/v1/blocks/active/count
curl -i http://localhost:8080/api/v1/blocks/1/active/exists
curl -i http://localhost:8080/api/v1/blocks/2/active/exists
curl -i http://localhost:8080/api/v1/blocks/99
curl -i http://localhost:8080/api/v1/blocks/2/active
curl -i -X POST http://localhost:8080/api/v1/blocks -H "Content-Type: application/json" -d "{\"id\":3,\"name\":\"Anvil\",\"active\":true}"
curl -i http://localhost:8080/api/v1/blocks/3
curl -i http://localhost:8080/api/v1/blocks/active/count
curl -i -X PATCH http://localhost:8080/api/v1/blocks/3/deactivate
curl -i http://localhost:8080/api/v1/blocks/3/active/exists
curl -i -X DELETE http://localhost:8080/api/v1/blocks/3
curl -i http://localhost:8080/api/v1/blocks/3
curl -i -X POST http://localhost:8080/api/v1/blocks -H "Content-Type: application/json" -d "{\"name\":\"Anvil\",\"active\":true}"
curl -i -X POST http://localhost:8080/api/v1/blocks -H "Content-Type: application/json" -d "{\"id\":3,\"name\":\" \",\"active\":true}"
curl -i -X POST http://localhost:8080/api/v1/blocks -H "Content-Type: application/json" -d "{\"id\":3,\"name\":\"Anvil\"}"
curl -i -X PATCH http://localhost:8080/api/v1/blocks/99/deactivate
curl -i -X DELETE http://localhost:8080/api/v1/blocks/99
```

Open the repository in VS Code:

```bash
code .
```

Inspect:

- `MortarBlockRepository.findById`
- `MortarBlockRepository.findAll`
- `MortarBlockRepository.findActiveById`
- `MortarBlockRepository.countActive`
- `MortarBlockRepository.existsActive`
- `MortarBlockRepository.save`
- `MortarBlockRepository.deactivate`
- `MortarBlockRepository.delete`

The CLI command `mortar --help` should print available commands. `mortar-lsp` is
a stdio language server, so it is expected to be started by VS Code rather than
used as an interactive command.

Stop the Docker runtime with:

```bash
docker compose down
```

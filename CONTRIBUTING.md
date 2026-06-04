# Contributing

Sequel Backend Demo is a public demo for Sequel libraries. Keep changes small,
tested, and focused on showing realistic backend usage.

## Standards

- Java 21.
- Spring Boot 3.5.x.
- PostgreSQL 16 for database evidence.
- Gradle wrapper only.
- No wildcard imports.
- Mortar usage stays in infrastructure adapters.
- Domain and application code must not import persistence infrastructure.
- Tests must pass before a change is called complete.

## Verification

```bash
gradlew.bat check --no-daemon
```

Use Docker Desktop for Testcontainers-backed tests.

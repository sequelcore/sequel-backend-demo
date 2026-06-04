# Architecture

Sequel Backend Demo uses a small Clean Architecture shape:

- application-facing client ports live in `dev.sequel.demo.backend.clients`;
- PostgreSQL and Mortar usage live in
  `dev.sequel.demo.backend.clients.postgres`;
- Mortar JDBC wiring is explicit in the PostgreSQL adapter package;
- tests assert SQL at the adapter boundary;
- Testcontainers proves the adapter against PostgreSQL 16.

Mortar is intentionally the only Sequel library used in the first version.
Future Vigil integration should be added only after the Mortar demo remains
clear, tested, and easy to inspect.

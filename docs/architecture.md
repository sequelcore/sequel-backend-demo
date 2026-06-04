# Architecture

Sequel Backend Demo uses a small Clean Architecture shape:

- application-facing client ports live in `dev.sequel.demo.backend.clients`;
- HTTP request handling lives in `dev.sequel.demo.backend.clients.http`;
- PostgreSQL and Mortar usage live in
  `dev.sequel.demo.backend.clients.postgres`;
- Mortar JDBC wiring is explicit in the PostgreSQL adapter package;
- tests assert SQL at the adapter boundary;
- Testcontainers proves the adapter and HTTP surface against PostgreSQL 16;
- Docker Compose runs the public demo with PostgreSQL and seeded data.

The HTTP adapter demonstrates every current Mortar-backed repository shape in
the demo:

- generated `findById`;
- generated `findAll`;
- DSL predicate read;
- scalar `count`;
- scalar `exists`;
- `INSERT ... RETURNING`;
- row-count `UPDATE`;
- row-count `DELETE`.

Mortar is intentionally the only Sequel library used in the first version.
Future Vigil integration should be added only after the Mortar demo remains
clear, tested, and easy to inspect.

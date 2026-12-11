# Evaluation dependency

Unmodified SQL from [pgledger](https://github.com/pgr0ss/pgledger) revision
`d591b7693a89ddcdb527c2e59f4f702983235f69`, inspected 2026-10-11.
`pgledger.sql` is MIT licensed; retain `LICENSE`.
The upstream vendored `ulid-to-uuid.sql` and `uuid-to-ulid.sql` helpers are
BSD-3-Clause licensed; retain `LICENSE-pgsql-ulid`.

Included only to make the internal cash evaluation reproducible without network
access during tests. This is not a production dependency selection. The demo
adds tenant-scoped command identity, receipt/debt allocation and holder authority;
pgledger supplies atomic transfers and balances in the same PostgreSQL transaction.
The demo passes integer minor units, while upstream accepts numeric amounts.
Its fresh schema bootstrap is not a production migration/upgrade mechanism.

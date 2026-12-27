# Database component

The backend persists pricing-run summaries in an embedded, file-backed H2 database. SQL structure is maintained in [schema.sql](schema.sql); the backend applies it at startup.

The default database file is `panamamatrix.mv.db` in this directory. It is generated locally and ignored by Git. Each row records run ID/time, option count, pricing-kernel latency, and average price, Delta, and Gamma. Per-contract records are deliberately not stored, keeping the high-throughput pricing path separate from the reporting history.

Configuration environment variables: `PANAMAMATRIX_DB_PATH` (H2 file path or `jdbc:h2:` URL), `PANAMAMATRIX_DB_SCHEMA` (schema SQL path), `PANAMAMATRIX_DB_USER`, and `PANAMAMATRIX_DB_PASSWORD`. Defaults are intended for local development only; set credentials and apply appropriate access controls before any shared deployment.

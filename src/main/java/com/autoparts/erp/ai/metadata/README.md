# Dynamic ERP business metadata — Phase 1

`BusinessSchemaCatalog` discovers the business schema visible to the dedicated
`aiToolJdbcTemplate` datasource. It reads PostgreSQL `information_schema` and
catalog metadata and returns immutable table, column, and foreign-key records.

## Security properties

- Uses only the `aiToolJdbcTemplate` bean backed by `aiToolDataSource`.
- Does not use the primary application datasource.
- Only discovers tables for which the connected database role has `SELECT`.
- Only includes columns for which the connected role has column-level `SELECT`.
- Excludes authentication/authorization tables and credential-like columns from
  the model-facing metadata.
- Includes a foreign-key relationship only when both endpoint tables are visible.
- Does not execute SQL supplied by an LLM and does not grant database privileges.

The PostgreSQL role's grants remain the authoritative security boundary. The
metadata filters are additional defense-in-depth, not a replacement for least
privilege.

## Usage

Inject `BusinessSchemaCatalog` into the next query-planning component and call
`discover()` to obtain a `BusinessSchemaSnapshot`. The next phase will transform
this snapshot into a bounded business vocabulary and validated query-plan
context. Do not expose the raw snapshot directly to an untrusted client.

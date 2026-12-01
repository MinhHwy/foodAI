# Database setup for the MVP checkpoint

## Optional REC04 pricing metadata (prepared, not applied)

After DATA02, the new `migrations/drafts/20261128_rec04_price_metadata_forward.sql`
adds four nullable columns; no old row backfill. Requires MySQL >=8.0.16, independent
staging identity/ownership/principal, scoped backup and a separately authorized permit.
Drain runtime before DDL (implicit commit); never run with `--force` or on `foodai`.
Read expected input variables in the SQL; do not derive them from the target server.
No script here runs automatically. Keep `ddl-auto=validate` and existing credentials.

Deploy metadata first, then REC04-capable backend everywhere, then enable
`foodai.rec04.enabled=true` / `FOODAI_REC04_ENABLED=true`, then opt-in frontend.
Old binaries must not read newly imported purchase/range rows. Real price import
requires independent data/source approval and an exact write permit, not feature approval.
The rollback draft refuses if any new metadata is populated; never delete data to
force rollback. Tests currently use fixtures/doubles; real MySQL migration replay,
index/lock timing and SQL/API/UI price acceptance need separate authorization.

No SQL is run by the backend or local launcher. Keep `ddl-auto=validate`.

## Fresh developer installation (separate approval required)

`FoodAI_Consolidated_Database.sql` is the current, schema-only MySQL 8 baseline for a **new** `foodai_staging` on `127.0.0.1:3306`. It includes nullable nutrition, JSON diary snapshots, nutrition invariants, catalog keys, and center-coordinate bbox checks. It contains no users, meals, nutrition estimates or food mappings.

Before importing, inspect the server identity and check that the schema does **not** exist:

```sql
SELECT @@hostname, @@port, @@server_uuid;
SELECT SCHEMA_NAME FROM INFORMATION_SCHEMA.SCHEMATA WHERE SCHEMA_NAME='foodai_staging';
```

If a row exists, STOP. Do not drop, truncate, re-import, or use this baseline to upgrade it. Use a new isolated MySQL instance or request a separately reviewed upgrade. The baseline deliberately uses `CREATE DATABASE` without `IF NOT EXISTS`. Run it only after approval, with a client that stops at the first error; never use `mysql --force`. DDL implicitly commits.

Do not apply the legacy bbox migration or nutrition drafts after this fresh baseline: their final schema changes are already included. Verify all 18 application tables and run Hibernate validation before using it.

## Existing databases

Never re-import the baseline into `foodai` or existing staging. Back up and verify an isolated restore before any approved upgrade. Review `migrations/20261106_recognition_bbox_center.sql` only when the legacy bbox expressions are still present. The nutrition rollout remains a manually approved sequence:

1. `migrations/drafts/20261108_01_nullable_nutrition_schema.sql`
2. `migrations/drafts/20261108_02_classify_existing_nutrition.sql`
3. `migrations/drafts/20261108_03_finalize_nutrition_constraints.sql`

These are historical staging-tested drafts, not auto-run migrations. Record applied file hashes and pre/post verification; raw DDL is not idempotent. See `migrations/drafts/20261108_ROLLBACK.md`. Do not drop JSON snapshots or restore NOT NULL fields while valid history depends on NULLs. Prefer roll-forward; transaction rollback cannot undo all DDL.

## Catalog approval

`catalog/catalog-input.pending.json` preserves the 20 class IDs and raw labels. All final names/scope remain pending approval. Missing nutrition stays NULL; no zero-filling, assumed portion weights, or invented macros.

After separate approval, review `migrations/drafts/20261108_05_catalog_explicit_scope.sql` for catalog/mapping installation. It supersedes routine v2 in `04`; do not call both. Installing the routine is DDL. Its data body checks identities and supports safe reruns, but even a rollback-only call writes temporarily and can consume IDs. Do not call it with the pending manifest. No seed archive is approved here.

## Optional test-only fixtures

`fixtures/staging-e2e.fixture.sql` is for a newly owned, empty staging only, after separate approval. It prepares a scope marker, 20 clearly named `STAGING ONLY` pending foods/mappings and the sourced historical USDA egg fixture. These are test identities, not a production catalog. Its install call is commented out. No users or real data are copied. Do not install it on the current staging, which already has data.

Neither the fresh baseline nor the new fixture installer has been executed as part of checkpoint preparation. Static tests check schema/entity coverage, not MySQL execution semantics. A clean-instance restore/install test remains required before calling this a fully verified bootstrap.

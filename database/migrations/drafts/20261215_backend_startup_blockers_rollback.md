# Rollback — 20261215_backend_startup_blockers (DRAFT, nothing executed)

Companion: `20261215_backend_startup_blockers_forward.sql`. Same safety contract as
`20261108_ROLLBACK.md`: nothing here authorizes writes to an existing database.

## Preferred recovery: roll forward, keep the additive schema

- The forward step is additive only (one nullable `JSON` column + two new empty tables).
  Added columns/tables may safely remain while correcting code — do NOT drop them to
  "undo" a failed deploy.
- Fix the app/config and redeploy with `spring.jpa.hibernate.ddl-auto=validate` unchanged.
- Never switch `ddl-auto` to `update`/`create-drop` to silence validation.

## If removal is explicitly approved (maintenance window, after reviewed export)

```sql
-- DROP ORDER MATTERS: assessments (FK) first, then pois.
DROP TABLE IF EXISTS discovery_poi_assessments;
DROP TABLE IF EXISTS discovery_pois;
ALTER TABLE diary_items DROP COLUMN nutrition_snapshot;
```

- **Do NOT drop `nutrition_snapshot`** if any new diary history depends on it
  (export first; see `20261108_ROLLBACK.md` §Schema rollback).
- **Do NOT restore NOT NULL macros/portion** from draft `20261108_01` until a read-only
  preflight proves no NULL rows and no pending catalog/diary entries; never fabricate
  values to make a down-migration pass. (Not touched by this migration.)
- ALTER/CREATE/DROP implicitly commit — there is no transaction `ROLLBACK`. Record each
  executed statement in the deployment ledger; never blindly re-run ALTERs.

## Verification after any rollback

- Re-run the preflight SELECTs in the forward file (expected: items gone).
- Compare exact original foods/nutrition/diary/recognition fields against the verified
  backup (not just row counts); legacy JSON stays NULL until the owner edits an item.
- Backend must still start under `validate` — if it fails, the schema and entity model
  are out of sync again; extend the forward migration, don't force DDL from the app.

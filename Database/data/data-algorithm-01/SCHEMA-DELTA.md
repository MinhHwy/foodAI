# DATA-ALGORITHM-01 support schema — prepared, not applied

This is a scoped implementation draft for the approved Plan §6. No staging or
production SQL has run. Domain nutrition/price data is still pending source review;
no data migration or runtime catalog promotion is included.

- `admin_request_receipts`: principal/method/path/key unique, payload hash,
  pending/completed status and sanitized response, explicit UTC created/expiry.
  Application must enforce exactly24h TTL, UUIDv4 and canonical payload including
  If-Match. Authorization runs again before replay. Do not persist health payload,
  password, token or raw request body.
- `admin_catalog_metadata`: current revision and typed JSON metadata keyed by
  resource type/id. No copies of food/recipe catalogs and no stores/images.
  Service must validate domain parent and serialize mutation+ETag checks with locks.
- `admin_catalog_metadata_history`: append-only catalog provenance/approval
  revisions; unique type/id/revision and created index. User role/status history
  uses existing server-side AuditLog, not copied personal records.
- Existing `audit_logs`: append-only UPDATE/DELETE triggers, no enum alteration.
  Outcome projection to SUCCESS/DENIED/FAILED needs trusted server metadata;
  legacy client-provided actor/details are not trusted proof of Admin actions.

No role/account is provisioned. DBA must apply least-privilege grants to the
actual verified runtime account. API may INSERT/SELECT audit/history, never
UPDATE/DELETE/TRUNCATE. MySQL TRUNCATE uses DROP privilege; deny DROP/ALTER/TRIGGER
to runtime accounts. Triggers do not constrain privileged DBAs.

Forward requires session identity variables and matching `_phase1_scope` owner.
If any support table exists, stop for migration-ledger/hash verification rather
than silently declaring an incompatible partial deployment successful. MySQL DDL
is not atomic; record per-statement progress and use compensating recovery.
Do not use mysql --force: execution must stop on the first SQL/preflight error.

Rollback first disables new code; default retains schema and all records. The
optional script requires extra explicit empty-drop authorization and refuses
removal if any row exists. Append-only audit protections remain. Run under a
maintenance window with writers stopped; no unsafe concurrent emptiness check.

No fresh or shared DB has been reset. SQL syntax/privileges/concurrency still need
an authorized disposable MySQL instance. Static tests are not migration acceptance.

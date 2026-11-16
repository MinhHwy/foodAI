# MVP checkpoint preparation — 15 November 2026

Branch: `duyanh`. No commit, push, merge, reset, migration, or database data change was performed in this preparation.

## Changes prepared

- Tracked Spring properties contain environment placeholders instead of local MySQL/Cloudinary secrets. Existing credential property lines were retained verbatim in ignored `backend/config/credentials.local.properties`; the existing JWT file was not modified. No credential rotation occurred.
- Shared `.gitignore` protects private properties, captures, artifacts and dependencies while allowing the secret-free launcher, Java guard and example configuration to be versioned. Local `.git/info/exclude` no longer hides those shareable tools.
- `backend/config/Start-Local.ps1` remains the entry point. It loads both private files, retains environment credential overrides, enforces staging, validates resolved and actual datasource identity, and keeps Hibernate validation/no SQL initialization. `-ReadOnlyCheck` adds read-only pool connections and a random port for startup verification. No secret is passed on the command line.
- The consolidated SQL is now a current, schema-only **fresh staging baseline**, with no placeholder nutrition seed. Existing-database upgrades remain separately approved drafts. A pending 20-label catalog manifest and optional owned-empty-staging QA fixture installer are separate from the baseline.
- Browser scripts use the locked local Playwright dependency. Fixtures/provenance are in-repo; generated artifacts are ignored. Hostnames, server UUIDs, AI endpoint and fixture/artifact locations are configurable. Scope/identity checks remain mandatory. NutritionEndpointIntegrationTest is now explicitly opt-in with the same scope guard, preventing default test runs from touching the normal database.
- Root/backend/frontend/database setup documents and the AI/E2E contracts describe current behavior and approval boundaries.

## Verification in this preparation

| Check | Result |
|---|---|
| Backend mock/unit selection | 38 PASS, 0 FAIL/ERROR |
| Frontend regressions + static schema/catalog contracts | 23 PASS, 0 FAIL |
| Java test sources | Compiled, including portable opt-in hosts |
| Fresh baseline static coverage | All 18 entities / 174 mapped columns present |
| Lockfile dependency install | `npm ci --ignore-scripts` succeeded |
| Local startup with retained credentials | PASS, real staging, `validate`, read-only pool, random port; stopped afterwards |
| Existing local JWT | Byte-for-byte unchanged |
| Existing MySQL/Cloudinary credential lines | Preserved verbatim in private configuration |

The static SQL checks do not replace execution against MySQL. An assertion initially confused FK `ON DELETE` clauses with DELETE statements; it was corrected to check statement boundaries and the final suite passed. Node test spawning and dependency cache access required execution outside the workspace sandbox; these were environment restrictions, not application failures.

Historical Phase 11 (10 November) recorded 7/7 browser cases with real Cloudinary, YOLO, Spring and staging, including reload and retry without duplicate diary POSTs. It is historical evidence, not a rerun of the newly portable test hosts. Source reports/raw logs remain outside the repo; this document deliberately avoids publishing local credentials, tokens or user data.

## Safe commit groups

After reviewing the final diff, include the sanitized application properties, shared ignore rules, launcher/guard/template, current backend/frontend implementation and regression tests, portable opt-in hosts, package manifest/lockfile, licensed test fixtures, schema/catalog/QA SQL artifacts, draft migration documentation, and these setup/contracts documents. Review the changed recommendation/admin presentation as part of the UI diff.

Never add private `backend/config/application.properties`, `credentials.local.properties`, preservation receipts, captures/logs, `target`, `node_modules`, browser profiles/storage state, database backups, or generated artifacts. Never use a force-add on the whole config directory. No files have been staged by this preparation.

## Remaining release conditions

1. Approve and execute a fresh-baseline/fixture installation test on a new isolated MySQL instance. Do not reuse or reset existing `foodai_staging`. The new fixture installer has not been executed.
2. Approve real catalog names/scope for all 20 labels. The pending manifest is intentionally not executable production input. No seed archive is approved; no nutrition has been fabricated.
3. Re-run opt-in DB/browser E2E after portability changes, on verified owned staging with explicit write approval. Startup verification is not browser E2E or a Cloudinary authentication test.
4. Pin/checkpoint the matching AI repository separately, including bbox rounding implementation/tests and model artifact identity. No model or dataset was changed here.
5. Review historical secret exposure with the credential owner. Removing tracked defaults does not rewrite Git history; no local credential was changed or rotated in this task.

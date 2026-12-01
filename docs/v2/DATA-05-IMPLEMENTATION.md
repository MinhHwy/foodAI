# DATA-05 · Offline USDA nutrition pilot

## Architecture and scope

Explicit public USDA CSV acquisition → safe streaming CSV subset → PENDING human review manifest → offline Java validator → separately authorized staging-only nutrition transaction → existing DATA-02 calculator / Recommendation API → nullable nutrient subtotal UI. No new endpoint, schema change or migration. Existing catalog selection, recipes, cost/budget rules, Maps, AI and local credentials remain unchanged.

Sources and numbers: `Database/data/data05/PROVENANCE.md` and `sources.json`. Actual candidate extraction: **48 candidates / 12 of 13 ingredient keys / zero APPROVED / zero imports**. No reference is placed in a real catalog by unit tests. Foundation October 2026 + SR April 2018 + supporting October 2022, locally calculated archive SHA256 and actual UTC download times; no USDA checksum has been verified.

## Offline commands

From `D:/FoodAI` (no database/network/credential reads in dry-run):

```powershell
.\foodai-ai-service\venv\Scripts\python.exe -X utf8 -B foodAI/Database/tools/data05_nutrition.py --dry-run foodAI/Database/data/data05/mappings.pending.json
.\foodai-ai-service\venv\Scripts\python.exe -X utf8 -B foodAI/Database/tools/data05_nutrition.py --java-validate foodAI/Database/data/data05/mappings.pending.json
```

Java 21, compiled backend and `backend/target/local-runtime-classpath.txt` are required for Java validation. It validates approved selections only; zero approved does **not** mean candidates have been approved. Python dry-run checks candidate syntax and numeric bounds. The real-data extraction retained raw values; synthetic fixtures are confined to tests.

Acquisition is an explicit `--acquire FOUNDATION|SR_LEGACY|SUPPORTING --directory <new-ignored-directory>` operation against pinned official URLs; no automatic network fallback or collision overwrite. `--extract --foundation <zip> --sr-legacy <zip> --supporting <zip> --output <new-file>` requires matching acquisition receipts. Unsafe ZIP paths (including Windows normalization), duplicates, symlinks, counts, expanded size, malformed CSV and missing unit definitions fail closed. No bulk DB import.

## Staging import checkpoint — NOT EXECUTED

Owner must approve exact mappings and an explicit private permit independently of workflow approval. No ready-to-run write authorization is created here. Current mappings are all PENDING, so apply is blocked. Existing read-only principal cannot be used for writes. Do not create accounts, modify grants or edit credentials for this task.

Python exposes `--inspect-staging <subset>` and `--apply <subset>` with explicit `--authorization`, `--receipt`, `--rollback-draft` paths. Both require authorization before launching Java; inspection permits SELECT/metadata/row locks only, no insert. Apply adds only nutrition_references INSERTs. Default execution never reads DB credentials. Java reads `DATA05_DB_URL`, `DATA05_DB_USERNAME`, `DATA05_DB_PASSWORD` only after validation/authorization; populate privately from an existing Owner-selected local configuration, never command-line passwords or chat. Require MySQL TLS flags `useSSL=true&requireSSL=true` and exact `127.0.0.1:3306/foodai_staging`; actual JDBC and selected DB are rechecked inside transaction. This does not claim TLS server identity verification beyond those flags.

Private authorization contract example (documentation only; deliberately not authorized):

```json
{
  "task": "DATA-05", "approved": false, "operation": "--apply",
  "batchId": "owner-selected-batch", "expiresAt": "OWNER_SETS_UTC_WITHIN_24_HOURS",
  "subsetSha256": "EXACT_REVIEWED_DOCUMENT_SHA256",
  "selectedMappings": ["ingredientKey:fdcId:archiveSha256"],
  "principal": "OWNER_AUTHORIZED_EXISTING_WRITE_PRINCIPAL",
  "identityEvidencePath": "PRIVATE_INDEPENDENT_EXPECTED_IDENTITY_FILE",
  "identityEvidenceSha256": "HASH_OF_EXPECTED_EVIDENCE",
  "backupPath": "PRIVATE_SCOPED_BACKUP_FILE", "backupSha256": "HASH_OF_BACKUP"
}
```

Independent identity file has `expected` with host, port, database, hostname, serverUuid and owner, sourced from separately verified historical evidence, never populated from actual connection to make it pass. Permit binds its exact bytes and intended principal. Existing identity evidence may need a private documented projection prepared by Owner; no such file is synthesized here.

Backup must be created by a separately authorized read-only operation before writing, not by a DB dump of user data. JSON fields: `task=DATA-05`, UTC `createdAt` (within 24h), matching `expected`, complete `nutritionReferences`, `ingredients`, `recipes`, `recipeIngredients`, `recipeSteps` arrays sorted by id, plus `nutritionBeforeHash` and `dependenciesBeforeHash`. The Java canonical hash includes sorted column names, lengths and string values (JDBC DATETIME/TIMESTAMP normalized through the driver's `getTimestamp` to `Instant`, serialized as UTC `Instant.toString`; null distinct from zero), with a table marker before each dependency table. This uses the same connection's JDBC conversion semantics as Timestamp writes, without assuming a timezone for raw LocalDateTime or changing any server/JVM settings. The backup payload hashes, current DB projections and before/after dependencies must match. Missing/ambiguous serialization or drift blocks apply; do not replace a missing backup with an empty fixture. A legacy backup using local timestamp strings requires a newly verified backup/hash under this canonical policy; do not rewrite an existing backup or bypass a mismatch.

Runtime guard: expected hostname/UUID/owner/principal, no roles, correct owner marker, nutrition table InnoDB/base-table, no nutrition triggers or incoming FKs. Metadata visibility must be independently verified for the selected writer; narrow metadata visibility must not be assumed proof of no trigger. Actual permissions, schema constraints, MySQL isolation/concurrency and metadata visibility have **not** been tested in this implementation stage.

One explicit transaction, ingredient row locks before conflict checks, fixed nutrition INSERT through existing DataRepository. NEW/UNCHANGED/CONFLICT, same semantic payload unchanged (retrieval time alone does not update a row). Conservative conflict policy rejects *any* other existing ingredient reference rather than shadow it. Duplicate-key/deadlock propagates and rolls back; no retry, overwrite, ingredient/history edits or automatic cleanup.

Receipt contains exact subset/source/backup hashes, scoped before/after hashes, inserted IDs and unchanged IDs. Integrity scope is **nutrition references plus recipe/ingredient dependencies**, not the whole database. Rollback draft includes only inserted IDs with original source/numeric/time predicates; never executes, ends ROLLBACK and requires separate review/authorization. Output files are reserved before transaction; post-commit disk/connection errors can still leave an uncertain outcome. In that case stop and inspect staging/backup with separate authorization; never blindly retry. CLI suppresses exception details to avoid credential leakage.

## UI and calculation

Existing calculators perform quantity/per-serving math with state/gram guards. No density, source value, calorie or price invention. PARTIAL nutrient `knownSubtotal` is preserved in shopping context and displayed as **Phần đã biết — chưa phải tổng**; total remains null. UNKNOWN stays unavailable, valid real zero remains known. Cost subtotal display/budget eligibility is unchanged. Source names include `USDA_FDC:<type>:<release>`, record IDs remain FDC IDs and source dates retain distinct publication/retrieval semantics. Recipe estimates do not measure cooked meals.

Acquisition timestamps retain original precision in source/mapping manifests; persisted reference `retrieved_at` explicitly truncates to milliseconds to match DATETIME(3). Rollback predicates use the same persisted precision. Nutrient decimals are never silently rounded.

## Verification and handoff

### Reference-estimate amendment: offline preparation only

Requirement §8 and the amended Plan authorize **preparation**, not mapping approval, staging import or publishing recipe versions. New artifacts under `Database/data/data05/`:

- `reference-definitions.pending.json`: 10 Owner-selected FDC IDs, separate source/mapping/state reviews and original source bindings; all PENDING.
- `recipe-normalization.pending.json`: 5 new-version proposals / 18 before-after lines; quantities, units, steps and servings preserved, source recipe files unchanged.
- `conversions.pending.json`: water and soybean oil, both factors/source approvals NULL/PENDING. Water portion 93847 has a 1 ml / 1 g observation, not an approved factor; oil cup/spoon portions have no approved mL definition.

Commands from `D:\FoodAI` (preparation creates files exclusively and stops on any collision; never rerun into an existing proposal directory):

```powershell
.\foodai-ai-service\venv\Scripts\python.exe -X utf8 -B foodAI/Database/tools/data05_nutrition.py --prepare-reference-review --directory PRIVATE_NEW_REVIEW_DIRECTORY --portion-archive foodAI/artifacts/data05-usda-20261126-approved/FoodData_Central_sr_legacy_food_csv_2018-04.zip
.\foodai-ai-service\venv\Scripts\python.exe -X utf8 -B foodAI/Database/tools/data05_nutrition.py --validate-reference-review foodAI/Database/data/data05
```

The Java validation path is pure offline and returns `REFERENCE_REVIEW_ONLY`, approved=0, eligibleForStagingApply=false, databaseAccess=false. Python independently compares candidate/source recipe content with the preserved repository files before Java validation; self-recomputed proposal hashes cannot replace that baseline. Missing runtime classpath/compiled classes blocks validation rather than connecting to a database or falling back to apply.

No recipe/state apply command was added. Existing `--apply` still handles only approved nutrition references for compatible existing ingredient/state, with fresh separate Owner permit, independent identity and backup. Proposed new ingredient/recipe keys are **not persisted** by this amendment. Actual normalization/publishing requires separately approved exact apply scope/tooling and authorization.

`ReferenceRecipePreparation` separates source-record review from estimated mapping and completeness. Optional future estimated subsets require exact source linkage and three explicit reviews; tofu additionally requires reviewed recipe applicability. The mass helper requires a reviewed product/version/conditions-bound source, correct g/mL versus g/L and exactly representable decimals. It is not wired into runtime catalog calculation. Existing UNKNOWN-state, raw nutrient, qualifier, duplicate and temporal guards remain.

UI wording now states completeness is not nutritional verification and reference products can differ from actual products. Source licenses, nullable metrics, budget eligibility and existing API shape remain unchanged. Five RAW/G selections may be reviewed ahead of the remaining five; **0 real mappings approved / 0 imported**. Historical QA results are unchanged; amendment unit tests are reported separately in `work/DATA-05/04-impl-notes.md`, with fresh logs under `evidence/reference-estimate-implement-20261126/`.

Review corrections R-H1/R-H2: CSV nutrient/food identifiers are unique before filtering (identical and conflicting duplicates both reject); production JDBC row mapping canonicalizes both modern LocalDateTime and legacy Timestamp driver representations before idempotency/integrity comparisons. Non-null publication dates, changed/null dates, retrieval-time-only reruns and backup hash round-trips have offline regressions. Original source archives/mappings remain unchanged and PENDING; no staging inspection/apply is authorized by these corrections. QA and independent Review must re-verify before closing findings.

Implementation evidence: `work/DATA-05/evidence/implement-active/`. Commands, counts and raw exits are recorded in implementation notes; initial failures are preserved. All database tests are mocks, arithmetic fixtures or local files. Browser harness and master workbook are test-stage only and were not edited. P5 browser QA and actual P6 import/SQL/API/UI remain unexecuted; mapping review and separate write/runtime authorization are required. No claim of complete nutrition coverage, live PASS or production readiness.

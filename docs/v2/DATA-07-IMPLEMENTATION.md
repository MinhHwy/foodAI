# DATA-07 — Vietnamese recipe catalog

25 pending original recipe drafts extend the existing 5 toward a total of 30. New distribution:10main/5soup/5side/5breakfast. They are not kitchen-tested, not imported, and not published merely because offline validation passes. Existing schema, public API and product frontend are unchanged.

The pending manifest is `Database/data/data07/authored-recipes.pending.json`. Duration estimates and processing-aid limitations become ordinary recipe steps, visible through existing API/UI. Category/time metadata is not a new API field. `PROVENANCE.md` distinguishes authoring permission, source/reference approval, completeness, recipe-data approval and staging-operation authorization.

## Offline commands

After targeted backend compilation, from workspace root:

```powershell
.\foodai-ai-service\venv\Scripts\python.exe -B foodAI/Database/tools/data07_recipes.py validate --manifest foodAI/Database/data/data07/authored-recipes.pending.json --context foodAI/artifacts/data06-authorized-import/after-batch-4/scoped-backup.json
```

Validation does not read credentials or connect to MySQL. Context is a private, ignored catalog snapshot, not a portable production seed. On another machine the Owner must supply an independently verified equivalent context and approve newly bound artifacts; never fabricate a matching snapshot or alter the embedded hash to conceal drift.

## Explicit future data/operation authorization

Final Owner recipe receipt: task DATA07, schemaVersion1, operation FINAL_RECIPE_APPROVAL, approved=true, reviewedBy/reviewedAt, exact manifestSha256/catalogContextSha256 and exactly25approvedKeys. Supply receipt path and trusted out-of-band SHA256 via `DATA07_OWNER_RECEIPT_PATH` and `DATA07_OWNER_RECEIPT_SHA256`. Never derive authority from the supplied untrusted receipt itself. No such final receipt is created by implementation.

Python export produces five key-list batches only after receipt binding. Java still strictly validates all recipe content. Database modes require `--live-opt-in`, separate operation authorization, independent historical expected identity path/hash and explicit identity (including principal), expiry<24h. `DATA07_DB_USERNAME` and `DATA07_DB_PASSWORD` are used only after all file checks; no local credential fallback or secret output. Target fixed127.0.0.1:3306/foodai_staging with TLS. No provider requests or retries.

Inspect output is a fresh identity/createdAt/Snapshot object. The operation permit binds approved boolean, operation APPLY/ROLLBACK, exact expiry/identity, manifestHash/contextHash/approvalPin, backupHash/beforeHash,1–5recipe keys, maxNewRecipes0–5 and receiptHash for recovery. The wrapper binds task/CLI operation, same expiry/identity, backupPath, identityEvidencePath/SHA256 and receipt file path/SHA256 for rollback. No execution is authorized by this documentation.

The adapter uses an outer Spring transaction around existing DataRepository imports, publication of only newly inserted owned rows, guards and canonical checks. Idempotency maxNewRecipes=0 returns UNCHANGED only on exact PUBLISHED content/provenance/lines/steps. Never promote a pre-existing DRAFT, update legacy rows or silently change a source. Unique conflicts propagate once, no retry. A receipt-write failure after commit requires read-only reconciliation, never blind reapply.

Recipe writer/reader convention is UTC. Ingredient/nutrition context guards use the historical Asia/Ho_Chi_Minh JDBC calendar explicitly; this does not change their rows or system timezone, hardcode an offset, or change legacy readers. Backup values use strings/null to preserve decimal scales and canonical round trips.

Recovery requires original owned receipt and current fresh backup/permit. Check unchanged row hashes/children, reject unexpected incoming references/triggers/views/engines and remove only owned steps/lines/recipe. It is a real deleting recovery operation; for future acceptance a separately authorized outer rollback-only transaction with COMMIT forbidden must prove restoration without permanently deleting the imported recipes. No recovery/DB operation has run during implementation.

## Compatibility and remaining acceptance

Existing POST /api/v1/recommendations/menus, candidate cap30, quantity scaling, shopping meal/all and Cook at Home remain unchanged. Existing endpoint constraints and missing-cost policy apply. Tests use fixtures and affected existing suites only; no test fixture is imported. Expected arithmetic is ingredient-based ESTIMATED, not a measured cooked recipe or store quote.

37DATA06 references have offline proposed recipe use;27remain unused/Pending; all5DATA05 references appear. Broccoli kcal=null; salt/oil/water/sugar/tofu nutrition and two old conversions remain unknown/null. Actual recipe import, read-only SQL/API/UI and full TC-DATA06-18 closure remain pending authorization and evidence. No claim of full64coverage, actual30published recipes, real provider/native-device acceptance or full release.

Implementation results and exact hashes are recorded in `work/DATA-07/04-impl-notes.md`; historical DATA06 evidence is preserved, not rerun or relabelled as fresh QA. Official casebook updates occur only in Test stage.

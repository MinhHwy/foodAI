# DATA-08 — Regional Price Catalog

## Simplified-price amendment implementation — 2026-11-28

Approved Requirement b4fa8580f61b9ce2 and Plan 179a6116b9e94511.
Added stdlib-only `Database/tools/data08_collect_prices.py`: single worker,
3-second minimum interval (or stricter robots delay), 60 attempts including policy
and redirect hops, six categories, 10-minute run, 15-second request timeout,
2MiB response cap, three redirect hops, exact HTTPS origin, no retries/assets/DB.
An HTTP/transport challenge or unresolved policy stops collection.

Policy inspection only (creates a new output directory; exit 2 until reviewed):

```powershell
.\foodai-ai-service\venv\Scripts\python.exe -B foodAI/Database/tools/data08_collect_prices.py --origin https://www.nongpro.com --terms-url https://www.nongpro.com/ho-tro-khach-hang/dieu-khoan-va-dieu-kien-giao-dich-chung-12.html --out work/DATA-08/evidence/NEW-POLICY-RUN
```

Do not rerun merely to refresh an old observation. Collector `--reviewed-policy`
must bind the freshly inspected policy hashes, actual source-level usage basis,
reviewer and region evidence; these are reviewed inputs, not a generated license.
Provide explicit `--category` seeds (at most six) and optional `--definitions`
with existing ingredient keys / exact reviewed product names. Matching produces
PROPOSED only. It does not approve mappings or authorize DB operations.

Factual extraction keeps title/URL/original VND price/declared mass/region/time,
Decimal VND/kg and ESTIMATED purchase basis. Missing data stays UNKNOWN; no images,
product descriptions, yield factors or invented price ranges are stored.
Validator supports 20–77 context-bound targets, <=231 observations, <=3 per key,
<=10 sources. Purchase estimates must remain CATALOG_ONLY and cannot export with
legacy receipts. The shared model/API/import transaction guards are unchanged.

Actual result: **0 products collected, 0/77 newly mapped, 0 prices import-ready,
0/30 newly price-complete recipes demonstrated**. NongPro robots 200; source reuse
policy unresolved. Alternative Kiến Thành Food probe failed before product fetch.
These are execution blockers, not proof either merchant legally forbids all factual
price use. Existing five historical price candidates were not refreshed or imported.
See `work/DATA-08/evidence/implement-estimated/` and current implementation notes.

Remaining older sections describe the preserved legacy path and historical evidence.

## Current scope

Offline implementation for DN_PILOT, using the existing ingredient_reference_prices table, DataRepository.importPrice, UTC price reader, calculator and recommendation engine. Public API/schema/production UI remain unchanged. There are 20 targets, 6 priority ingredients, **0 verified/approved price observations** and no database imports. Data completeness and merchant/rights verification are separate. Targeted unit fixtures are synthetic and never catalog data.

Actual future prices, rights, edible/net quantities, store applicability, source timestamps and valid source identifiers are still required. Three target recipes cannot be declared fully priced merely because code/tests pass. See Database/data/data08/PROVENANCE.md and work/DATA-08/evidence/plan-refinement/PRICE-COLLECTION.csv.

## Offline validation

From D:/FoodAI, after targeted backend compilation:

```powershell
.\foodai-ai-service\venv\Scripts\python.exe -X utf8 -B foodAI/Database/tools/data08_prices.py validate --document foodAI/Database/data/data08/price-catalog.pending.json --context foodAI/artifacts/data06-authorized-import/after-batch-4/scoped-backup.json
```

The context is an existing private ignored catalog snapshot, not a portable production seed. No credentials or MySQL are used by validate. The current result is NO_APPROVED_QUOTES; targets may validate while apply remains blocked. Python structural validation/export is not a substitute for Java semantic validation, which always runs before a database operation. Missing context on another machine requires an independently verified equivalent baseline and fresh approval, never invented rows or silent hash edits.

## Quote document

Root: task DATA-08, schemaVersion 1, approved false, status PENDING_OWNER_PRICE_APPROVAL, region DN_PILOT, exact catalogContextSha256, 20 targets and up to 60 observations (up to 3 per target). Each target binds ingredientKey, state, full ingredientRowSha256 and priceStatus UNKNOWN until separate data review. Source inventory can contain UNKNOWN candidates; no point may use them.

A POINT proposal requires unique id, ingredientKey/state/definition hash, region, REVIEWED_PROPOSAL status, edibleBasisVerified, conditions (REGULAR_RETAIL or UNCONDITIONAL_PROMOTION), VND amount/basisQuantity/unit, INCLUDED tax status, observedAt/retrievedAt/sourceUpdatedAt, sourceId/sourceRecordId and observationEvidenceSha256. PIECE requires pieceSpecificationVerified. Amount and basis must be positive and fit SQL DECIMAL(18,6); a guessed zero or implicit net weight is rejected. For a package, basis is the verified corresponding net edible quantity, not a guessed trim yield. A recipe in grams still cannot use an unrelated ML/L/PIECE quote without existing justified conversion.

The referenced source must contain name, genuine HTTPS URL, non-UNKNOWN permission basis, permissionStatus EVIDENCE_REVIEWED and permissionEvidenceSha256. These fields are reviewed evidence claims bound by the external Owner receipt, not legal conclusions automatically verified by software. Canonical sourceRecordId must retain store/region/instant/specification distinctions; do not truncate/reuse an ID for a changed quote. Duplicate source identities or repeated proof for the same ingredient/source/instant are rejected.

UNKNOWN proposals require a reason and no importable amount. INTERVAL_SOURCE requires lower/upper/basis/source evidence and no amount. It remains range-only. Comparable scalar points are grouped by ingredient, dimension and conditions; one point yields null interval endpoints. Confidence/sample metadata and ranges are catalog artifacts, not new API fields. Seven-day freshness, UTC millisecond precision and source validity are checked without date shifting. Shorter promotions cannot enter the point writer.

## Separate data and operation approval

Owner receipt: schemaVersion 1, task DATA-08, operation FINAL_PRICE_APPROVAL, approved true, exact documentSha256/contextSha256, region DN_PILOT, reviewedBy/reviewedAt and exactly the proposed scalar approvedIds. Provide its real path via DATA08_OWNER_RECEIPT_PATH and its independently trusted SHA256 via DATA08_OWNER_RECEIPT_SHA256. Do not derive trust by hashing an untrusted receipt and approving it automatically. The real empty catalog cannot be authorized for import; interval-only catalogs are also blocked before credential input.

Export emits batch key lists only; operationApproved remains false. Database CLI modes inspect-staging/apply/rollback require --live-opt-in, an independently authorized operation file and a new output path. Operation file binds task/mode/approved flag/expiry under 24h, independent identityEvidencePath/SHA256, expected hostname/UUID/principal/owner and actual staging endpoint. Apply/recovery also bind a recent scoped backup and canonical before hash, exact subset/context/receipt pin, batch IDs (at most 20), maxNewRows and receipt hash for recovery. Preserve old prices and protected tables. No database mode has been executed in this implementation.

DATA08_DB_USERNAME/DATA08_DB_PASSWORD are read only after offline source/authority checks. No credentials are hardcoded or taken from fallback local configuration. Never pass passwords on the command line or store them in evidence. Data/Plan approval alone does not authorize SELECT, INSERT or DELETE. Do not use production foodai. An empty document fails before DB credentials and no output receipt is created.

## Transaction, no-op and recovery

PriceBatchImporter reuses the existing staging guard, snapshot hash policy and writer, wrapped in one same-DataSource Spring transaction with UTC JDBC binding. Guards check independent identity, owner/roles, schema/engines/triggers/dependencies, protected 77 ingredients/69 references/30 published recipes and before hashes. Ingredient and price rows are locked; apply writes only new price rows. SQL unique conflicts or post-write/guard/hash failures propagate and roll back, without retries. Identical existing quotes return UNCHANGED; changed quotes with the same identity fail, never update.

Receipts bind owned price IDs/observation IDs/row hashes and before/after canonicals. A receipt write failure after commit requires manual read-only reconciliation; never blindly retry. Recovery requires the original immutable receipt, fresh explicit recovery permit/current backup and unchanged locked rows/dependencies. It deletes only exact owned price rows and verifies the original pre-batch canonical. No automatic cleanup or committed compensating rollback is authorized. Old/expired quote documents may require separate approved handling rather than bypassing freshness rules for later recovery.

Test stage must separately prove no-op and rollback on an isolated environment or mandatory outer ROLLBACK transaction with COMMIT/autocommit/DDL forbidden, same-connection proof and an independent post-check. Those unit transaction doubles are not actual staging evidence. Existing DATA05/06/07 data/evidence remains protected.

## Tests and remaining acceptance

Focused Java tests: PriceCatalogPreparationTest, PriceBatchImporterTest, PriceCalculationCompatibilityTest and the new DATA08-only method in JdbcRecommendationCatalogTest. Focused Python: Database/tests/test_data08_prices.py. No historical full suites, browser, provider or MySQL are required for these checks. Actual results/raw exits/source hashes live in work/DATA-08/04-impl-notes.md and evidence/implement/.

Still pending: real quote acquisition/rights, Owner subset approval, authorized staging guard/backup/import/no-op/rollback and SQL–API–UI price acceptance. Keep DATA07 acceptance, TC-DATA06-18, 27 unused nutrition references, Low documentation backlog and deferred tasks unchanged. API/UI intervals remain REC-04; no full-system/release claim.
# Current typed v2 offline checkpoint — 2026-11-29

Implemented Plan§13 using existing16-path allowlist. DATA08-local immutable
metadata carries cost_basis/amount_upper/valid_until/price_conditions to an atomic
price-only INSERT in PriceBatchImporter. No shared DataModel/DataRepository,
product schema/API/reader/frontend changes. REC04 contract remains authoritative.

`data08_prices.py export` supports schemaVersion2 +pricingContract REC04_V1 and
v2 external Owner receipt; it invokes the same pure Java validator via offline
`Data08PriceImport.java --validate-receipt document context receipt trustedPin`
before producing batches with exact original typed observations and source data.
No DataSource or credential path is entered by these offline modes. v1 remains
explicit legacy; historical ownership receipt digests remain readable. v1 receipt
cannot authorize v2, and legacy no-op refuses metadata-bearing rows.

Typed apply/rollback capability requires separately authorized operation permits
and checks all4existing metadata column definitions plus enforced CHECK semantics,
independent staging identity, UTC, snapshots/backup pins/rowcaps/ownership. Same
identity with changed typed metadata is a conflict, never UPDATE. Expiry crossing
during apply rolls back atomically. These paths were exercised with JDBC/transaction
doubles only; no actual database execution is claimed. Live MySQL CHECK formatting,
driver/schema/permission compatibility still requires future authorized preflight.

Real catalog remains0quotes;35historical observations are unchanged and unapproved,
0importable/runtime accepted. Current source-use blockers and actual SQL/API/UI
acceptance remain open. No new source requests, DB/provider/native run or workbook
change. Targeted unit results and raw commands are in
`work/DATA-08/evidence/implement-v2/`; see current04notes for final counts and scope.


# REC-04 — Price-aware recommendations

## Behavior

The existing POST `/api/v1/recommendations/menus` remains JWT protected and read-only.
Omitting `pricingMode` (or using `LEGACY_SCALAR`) retains legacy response fields,
constructor compatibility, scalar calculations and statuses. New `pricing` fields
are absent, not null placeholders, in legacy JSON. No global mapper/auth change.

Explicit `pricingMode: "PRICE_AWARE_V1"` requires backend feature enablement and the
complete four-column metadata schema. Otherwise the existing error envelope returns
503 `RECOMMENDATIONS_NOT_CONFIGURED`; no silent fallback. The response acknowledges
`pricingVersion: "REC04_V1"`. The web form offers an explicit pricing-mode selector.

The new mode reports ESTIMATED prices independently of completeness:
PURCHASE_MASS_ESTIMATE, EDIBLE_MASS_REFERENCE, LEGACY_UNSPECIFIED, MIXED and UNKNOWN.
Legacy rows are not backfilled or relabelled VERIFIED. Unit prices retain their
source, region, observation time and known expiry. Cost ranges cover ingredients,
dishes, meals, the whole menu and ALL_MENU/MEAL shopping scopes. Shopping LineRefs
partition demand without counting a line twice or merging conflicting metadata.

Upper bound <= budget permits a reference-budget recommendation. An interval crossing
the budget is uncertain, returned only with `allowUnverifiedCost=true`. Missing prices
cannot assert within-budget, and a known lower bound over budget is never accepted.
There is no invented midpoint, range percentage, yield factor or package quantity.
Scalar cost projection uses actual point contributions only; it does not disguise a
range upper bound as a scalar quote. Nutrient calculations and nullable values remain
on the existing calculator path.

The pricing helper uses decimal arithmetic, sums raw contributions before rounding,
and rounds lower down / upper up for conservative displayed bounds. KG/G and L/ML
stay within dimension. PIECE or mass/volume conversions without supported evidence
remain unavailable. Server evaluation uses one UTC Instant throughout catalog and
engine. Age <=7 days is inclusive; expiry is exclusive and can shorten eligibility.
The loader filters eligible rows before newest selection and reads DATETIME metadata
with explicit UTC interpretation, preserving the DATA05/07 nutrition reader behavior.

The UI displays basis, unit price, range, source/date/region/expiry and an explicit
warning that purchased-mass estimates do not verify edible yield, sufficiency after
trimming, package purchase totals or shipping. It renders server shopping-scope costs
from the response snapshot, not unsent form edits. Cook at Home/Eat Out, memory-only
context, request aborts and session cleanup retain their existing flow; price viewing
never requests GPS, Places or tiles.

## Schema and deployment (not executed)

Draft SQL files under Database/migrations/drafts add only nullable `cost_basis`,
`amount_upper`, `valid_until`, `price_conditions`, their checks and an indexed
ingredient/region/time lookup. No old row update or data seed. Shared DataModel,
DataRepository, RecipeCalculator and DATA08 importer/crawler are unchanged.

Separate authorization is required for any real database action. Use the SQL file's
independent identity/principal/ownership/permit/backup bindings; drain runtime before
DDL. MySQL DDL implicitly commits. Rollback refuses metadata-bearing rows and must
never delete data to force old-schema compatibility. Actual MySQL SQL execution,
index plans and locking have not been verified by static tests or JDBC doubles.

Order: authorized additive migration → updated backend on all instances → feature
flag → frontend opt-in → separately approved real-price import. Old binaries must
not read newly imported typed purchase/range rows. With the new backend, legacy
filtering remains active whenever metadata exists, independently of the feature flag.
A partial metadata schema fails closed instead of masquerading as an empty catalog.

Feature configuration after the above steps: `foodai.rec04.enabled=true` or process
environment `FOODAI_REC04_ENABLED=true`. Default is false. No local credentials need
to change. `ddl-auto=validate` stays intact. Do not run deployment commands merely
because offline tests passed.

## Verification scope

Targeted backend tests: RecommendationPricingTest, RecommendationEngineTest,
RecommendationControllerTest, RecommendationServiceTest, JdbcRecommendationCatalogTest.
Frontend: recommendations.test.cjs and meal-shopping-context.test.cjs; SQL static
checks: Database/tests/rec04-pricing-schema.test.cjs. Raw results and source preservation
are in work/REC-04/evidence/implement; current counts are in 04-impl-notes.md.

`frontend/tests/fixtures/rec04-pricing.json` is SYNTHETIC_TEST_ONLY: complete negotiated
responses for local tests, not market prices, approved DATA08 data or a database seed.
No real DB/provider/runtime/browser campaign was used for implementation checks.
Browser responsive/accessibility/Cook/Eat/session fixture QA and testcase workbook
belong to the next Test stage, not this implementation approval.

## DATA08 handoff

DATA08 retains its 35 observations and blockers. REC04 can consume approved typed
price metadata once the schema exists; it does not authorize imports or silently
change the DATA08 exporter. A later authorized DATA08 adapter amendment must bind
approved source/mapping/basis/expiry to the existing subset receipt, independent
staging guard, backup and exact write permit. Unsupported original-observation
provenance is not disguised with fabricated URLs or authored-recipe URNs.

Real-price SQL–API–UI acceptance, actual migration replay, full-system acceptance and
release readiness remain Pending. Offline fixture success is not real-data acceptance.

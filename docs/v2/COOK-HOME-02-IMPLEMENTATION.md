# COOK-HOME-02 · Offline implementation checkpoint

Contract COOK_HOME_V1: work/COOK-HOME-02/02-contract.md.
Plan:2f0559d591277f5f. Implementation remains draft until data readiness is resolved.

## Implemented boundaries

- New JWT-protected POST `/api/v1/recommendations/cook-home/menus`; existing REC/
  chain endpoints unchanged. Strict request types, no-store,400/401/503 conventions.
- Cook-only DTO/service/advice; legacy engine and Cook share bounded expansion
  order/counters. No new optimizer framework, persisted combinations or migration.
- Decimal calculator: compatible canonical units,ceil portion scaling,raw range
  aggregation,one-time pantry allocation,pack rounding after aggregation,separate
  consumption/purchase,reserve and budget assessment. Missing values stay unknown.
- Price loader requires exact SHA256 pin and approved catalog,quality/source/
  identity/region/expiry metadata; median and evidenced weighted median supported.
  Observation amounts are normalized to the enclosing entry's unit/basis/state/
  region; distinct sourceIndex values are required. No unreviewed regional factors.
- Count/mass/volume conversions require ingredient-specific conversionFactors and
  conversionBasis in documented estimation evidence. A conversion estimate cannot
  be promoted to VERIFIED. Package size additionally requires explicit packBasis,
  packVerificationStatus and packSourceIndex0 referring to the first source;
  package status must match the entry status. No verified pack inferred from price.
- Search/recalculate keep exclusions and portions; backend provides all costs.
  FE has request revisions/cancellation,pantry quantity controls and static grouped
  Google Maps search URLs. No Google/Geoapify API calls or inventory guarantee.
- Eat Out-owned modules were not edited. Shared entry/router/events/index/package
  changes are limited to Cook integration and one unit-test script entry.

## Configuration — not enabled by this task

`foodai.data02.enabled=true` plus `foodai.cook-home.enabled=true` are required for
Cook beans. Runtime catalog pin: `foodai.cook-home.catalog-sha256`.
Default resource `data/cook-home-prices.v1.json` remains approved:false with no
entries. Missing/unapproved pin returns a Cook503 without preventing legacy
backend initialization. Do not enable flags or replace runtime data merely to
avoid missing-price results. No private configuration/credentials were edited.

## Remaining data gate

Cached30recipes reference50keys, but current staging IDs/published scope are not
verified under this task's authorization. Candidate is not runtime eligible.
Need read-only identity/catalog mapping permission, then concrete batch review
before price promotion. No runtime/live acceptance or claim that the product now
has complete verified ingredient prices. DATA08/TC29 remain Pending.

Unit/golden-snapshot evidence lives in work/COOK-HOME-02/evidence/.
Browser/live Test requires approved04 and its stage gate; not executed here.

# DATA-08 — Da Nang price pilot provenance

## Current amendment: public ESTIMATED purchase-mass references

Requirement §12 / Plan §12 supersede the earlier edible-only/merchant-confirmation
requirements below. No official quote or individual merchant confirmation is required.
Public access still requires source-level robots/terms/reuse review before collection.
Collected prices are ESTIMATED, never VERIFIED prices. Declared purchased net mass
may be normalized to VND/kg without claiming verified edible yield; unknown mass,
identity or conversion remains UNKNOWN. Freshness is 7 days from a new observation,
not from retrieving an old cached page. Known source expiry is still respected.

The current pending catalog still has 0 collected observations. On 2026-11-28,
NongPro robots returned 200 and allowed public paths, but factual-price reuse remains
UNRESOLVED after reading the public terms. No product/category crawler dispatch was
made. An alternate source policy probe failed at transport and was not retried.
Evidence: work/DATA-08/evidence/implement-estimated/.

Purchase-mass estimates can be validated as catalog-only proposals, but cannot become
shared runtime price rows: the existing API/schema has no explicit purchase/edible
basis field. No false edibleBasisVerified flag, fake license, or contract change is
used to bypass this limitation. Existing legacy edible-verified proposals retain
their approved behavior; source permission is independent of price quality.

The remaining sections describe that legacy path and historical offline results.

The pending document contains **20 existing ingredient targets, 6 priority targets and 0 observations**. Every target is UNKNOWN. It contains no merchant price, approved feed, density, edible-yield factor, invented range or placeholder zero. Source entries are candidates with UNKNOWN permission, not approved suppliers. Existing DATA06 context/definition hashes are reused; ingredients, nutrition and recipes are not changed.

The priority recipes are DATA07 V18/V19/V20, each at two servings. Together they use broccoli 200 g, cauliflower 200 g, sweet potato leaves 350 g, okra 300 g, ginger 10 g and salt 3 g. Those quantities are ingredient usage, not required package purchases. They do not require new water/oil prices or mass/volume conversions. Raw edible definitions must match; a bunch/whole vegetable with unverified trim weight cannot be treated as the same edible basis.

Real observations must be collected with known source identity, store/Da Nang applicability, basis/net edible quantity, VND price, observation time, conditions/tax and permission evidence. A public storefront is not automatically an import/reuse license. Owner data approval and a separate staging-operation authorization are required. Do not use Geoapify, prices from another region, CPI, expired brochures, synthetic tests or guessed zeros as price data.

Point proposals are original quoted amounts and basis quantities, with evidence confirming their edible basis. Unknown observations may retain a reason and raw facts as unapproved metadata, but never have an importable scalar amount. One verified point is SINGLE_OBSERVATION, not a fabricated interval. Multiple comparable points may yield an observed min/max normalized within G/KG or ML/L; explicit source intervals stay catalog-only and never produce a midpoint or two invented independent observations. No API/UI bounds are added; that belongs to REC-04.

Source permission status, observation evidence SHA256 and definition row hashes are necessary inputs, not self-authorizing proof. A separate Owner receipt must bind exact document/context hashes and point membership and match an independently supplied trusted receipt pin. Only the validating parser can construct immutable prepared data. A flag inside this document cannot authorize writes.

Private source evidence without a supported real HTTPS source identifier stays blocked. Do not invent URLs or impersonate recipe-authored URNs/licenses. Owner publication of a minimal redacted observation source would require separate permission; no publication/commit/push is part of implementation. Evidence images/receipts containing PII stay private and Git-ignored.

ObservedAt is the actual observation instant, retrievedAt the evidence retrieval instant. Do not refresh a price by changing its date. Point imports are UTC JDBC transactions matching the existing price reader, without offset arithmetic, global timezone changes or legacy rewrites. The engine's seven-day age cutoff is not a merchant guarantee. A finite price validity must extend strictly beyond observedAt + seven days for runtime use; shorter interval-only observations may remain in the catalog but cannot be imported as points. Missing/expired/out-of-region/incompatible-unit prices remain unknown to the engine.

Refresh is an explicit reviewed observation batch, not a live retailer call per menu. New observations have new stable source identities; exact reapply is unchanged, conflicting reuse is rejected. Existing rows are never overwritten. Rollback is an explicitly authorized owned-batch operation, not automatic cleanup; real rollback/no-op/SQL–API–UI acceptance remains unexecuted.
# Typed v2 offline capability (2026-11-29)

Plan §13 adds internal REC04-compatible typed preparation and receipt/export.
It grants no source-use rights or price approval. All35 historical candidate
observations remain unchanged, **0 importable / 0 runtime accepted**. Real pending
catalog stays empty. Synthetic test inputs live only in tests/task evidence.

Typed schemaVersion2 binds pricingContract REC04_V1, explicit purchased-mass or
evidence-backed edible reference basis, original bounds/basis units, actual UTC
observation, exclusive optional expiry, conditions and source policy/evidence.
Permission review is distinct from price quality: permissionVerified never makes
an ESTIMATED quote or edible yield verified. Missing rights, unsupported identifiers,
date-only expiry ambiguity, conditional/member pricing and missing conversions
remain unavailable. No new source review or collection happened in this turn.

Receipt v2 must bind exact document/context hashes and selected eligible IDs, plus
independent trusted receipt pin. All policy/typed fields are transitively bound by
the immutable document digest. No legacy receipt downgrade, self-approval, URL/
license invention or normalization of missing values to zero. Multiple-source
catalog ranges are not collapsed into a runtime quote that loses source lineage.
Owner data approval, operation authorization and actual runtime acceptance remain
separate future steps; none is implied by offline capability tests.


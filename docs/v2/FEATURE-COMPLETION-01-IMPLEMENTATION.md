# FEATURE-COMPLETION-01 — offline implementation

2026-11-29. Implementation draft; not Test/Review acceptance. Requirement,
Contract and Plan are approved in `work/FEATURE-COMPLETION-01/`.

## Behavior and compatibility

Opt-in `CHAIN_REFERENCE_V1` prices one menu from a canonical chain, DN_PILOT and
RETAIL/ONLINE channel. Legacy and PRICE_AWARE_V1 retain their request/response
shape and constructors. Old selectors exclude rows carrying chain metadata;
they never flatten a chain quote into a regional legacy price.

`foodai.fc01.enabled` defaults false. Enabling requires reviewed registry and
schema readiness. Missing capability returns 503; a valid empty registry returns
an empty chain list only after readiness checks. Production registry remains empty.

GET `/api/v1/recommendations/chains` uses grouped eligibility counts. POST
`/api/v1/recommendations/menus/compare-chains` accepts only bounded recipe
references and the original opaque context hash. Both reuse authentication and
no-store responses. Compare rejects unknown/duplicate fields, duplicate keys,
invalid numeric types, body over 64 KiB and mismatched context (409).

One immutable repeatable-read snapshot supplies recipe content and requested
chain prices. Hashes pin recipe/ingredient metadata and exact UTF-8 canonical
quantities, not changing prices, budgets or chains. Comparison never generates
another menu. Missing prices, different bases, ties and overlapping intervals do
not produce a cheapest-chain claim. Only strict upper(A) < lower(B) supports
dominance. Cost calculations reuse REC-04 Decimal/outward rounding.

## Typed data and recovery

Typed document/receipt v3 explicitly identify FEATURE-COMPLETION-01 and
FC01_CHAIN_V1. External registry bytes, source policy, full scope and selected
observations are pinned. Source permission, independent subset approval,
provenance, purchase basis, bounds, conditions and freshness/expiry remain required.
Branch/online evidence does not prove uniform prices or stock across branches.

Legacy v1/v2 receipts retain digest semantics when all five new nullable columns
are null; non-null chain metadata is not silently stripped. V3 snapshot/receipt
hashes include metadata. No-op compares full metadata and refuses drift. Owned
rollback accepts valid historical expired documents only through recovery-only
preparation; direct apply still refuses that object, even with a valid permit.
Ownership, receipt integrity, permission, backup and operation guards remain.

CLI `--validate`, `--validate-receipt`, `--validate-recovery-receipt` accept the
explicit registry option before receipt arguments. Offline modes stop before
credentials/JDBC. Actual CLI subprocess tests assert the offline marker, with
DATA08 environment credentials removed. Import/inspect/rollback execution remains
unauthorized and was not performed.

## UI and local stores

The user explicitly loads chains, selects mode/chain/channel and generates a menu.
Recipes, ingredient quantities, instructions and provenance remain server values.
Comparison checks context, chain set, source permission, line coverage, shopping
partitions and server comparison status. Abort/revision/session guards discard
late responses; no registry request runs at bootstrap.

Choosing a comparison chain projects its server-priced shopping scopes into the
existing shopping context. It does not rewrite the original generated menu or
invent dish totals. Nearby receives the exact canonical chain ID. A valid chain
without local stores yields empty results, without switching chains/providers.
Haversine distances remain straight-line estimates. Grocery mode uses no map,
provider or implicit GPS; Directions retains destination only, without origin/key.
Restaurant mode clears grocery chain and consent, retaining existing Eat Out
discovery, error/retry, selection, Directions and session cleanup. New restaurant
menus, prices, cuisine and calories are outside this approved scope.

## Migration drafts — not executed

New forward/reverse SQL drafts add five nullable columns and two indexes on the
existing price table, with all-null legacy or complete scoped metadata CHECK.
They require independent identity/permit/backup/schema pins. Reverse DDL refuses
populated metadata. Existing migrations, schema/API outside the approved contract
and permission grants were not changed. MySQL DDL is not claimed transactional.
Static/JDBC-double success is not real migration or rollback acceptance.

## Verification and remaining acceptance

Evidence: `work/FEATURE-COMPLETION-01/evidence/implement/`.

| Offline milestone | Result | Log |
|---|---|---|
| Approved 22 backend classes, including actual offline CLI |266 Pass /0 Fail /0 Skipped |implement-final-backend.log |
| Frontend and static schema |224 Pass /0 Fail /0 Skipped |implement-final-frontend.log |
| Python legacy wrapper |13 Pass |implement-final-python-legacy.log |
| Python v3 wrapper |3 Pass |implement-final-python-v3.log |

Targeted failures and corrected reruns are retained; final counts do not sum
repeated runs. Synthetic fixtures remain tests only. Real catalogs stay unchanged:
35 observations, zero importable/runtime accepted, empty released chain/store data.
Scope and indexes/HEAD/protected artifacts are checked against the pre-task dirty
baseline, not against HEAD alone (`before.json`, `preservation.json`).

Pending: stage Test browser scenarios B01–B04; actual migration/CHECK/index/grants,
source-approved subset import/no-op/owned DB rollback and SQL–API–UI integration
DB-P01–03. Require their respective Test approval or separate source/DB/runtime
authorization. No DB/provider/live execution, collection, commit or push occurred.
Existing DATA-08, REC-04, LOCAL-STORES-01 and LIVE acceptance is unchanged.

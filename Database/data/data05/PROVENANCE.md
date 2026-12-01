# DATA-05 USDA offline candidate subset

Sources are the official [USDA downloads](https://fdc.nal.usda.gov/download-datasets/): Foundation Foods CSV October 2026, SR Legacy CSV April 2018 and supporting CSV October 2022 (needed by the older SR archive). Exact URLs, release labels, UTC download timestamps and locally calculated SHA256 are in `sources.json`. No claim of a corrected v2 is made. Original ZIPs and acquisition receipts are in ignored `artifacts/data05-usda-20261126-approved/`, never in Git.

USDA FDC data is public domain, published under [CC0](https://fdc.nal.usda.gov/); credit USDA FoodData Central. The hashes preserve downloaded bytes; they are **not USDA-published checksums or a USDA authenticity attestation**. Official checksum status is NOT_VERIFIED. Downloads used HTTPS; no API key or API call was used.

## Actual extraction

13 ingredient keys from the authorized read-only Requirement snapshot (5 recipes, 18 lines, zero references at that time). Strict search patterns produce **48 candidates across 12 ingredient keys**. Search is discovery only: **all 48 PENDING, zero approved, zero imported**. Rice vinegar has no candidate from these patterns; this does not prove it is absent from all USDA data.

| Ingredient | Candidates | Review prerequisite |
|---|---:|---|
| Cải mèo | 7 | Exact species/variety and edible portion |
| Nước | 4 | UNKNOWN state, recipe consumed quantity, L/ML conversion |
| Nấm mỡ | 2 | Species and UV processing; these are not interchangeable automatically |
| Cà rốt | 4 | Mature/baby and preparation |
| Dầu ăn | 12 | Exact oil, UNKNOWN state, ML conversion |
| Dưa chuột | 3 | Peel and variety |
| Bí đỏ | 1 | Species and skin/seed removal |
| Giấm gạo | 0 | Exact concentration/composition and conversion |
| Muối | 3 | Exact type and UNKNOWN state |
| Hành lá | 2 | White/green edible parts |
| Đường trắng | 3 | Exact product and UNKNOWN state |
| Đậu phụ | 2 | Firmness, coagulant and UNKNOWN processing state |
| Cà chua | 5 | Variety and preparation |

The six UNKNOWN ingredient states are not changed. No density, cooked yield or retention factor is inferred. Foundation energy selects nutrient ID 2048 when available, otherwise 2047; SR uses 1008. Protein/fat/carbohydrate IDs are 1003/1004/1005, with G units. Energy must be KCAL; values are per 100 g edible material. No 4/9/4 calculation, ID-number substitution or record blending.

`mappings.pending.json` retains descriptions, food publication dates, selected method, units, raw nutrient rows, missing fields, issues and archive hashes. The inspected CSV nutrient table has no explicit LOQ column. Foundation zero without LOQ qualification evidence and nonempty footnotes therefore require review and produce null rather than a measured zero claim. Three candidates have flagged qualification issues. Actual genuine unqualified zero is retained where supported; all-null references cannot be imported. No nutrition scalar is guessed or rounded to fit SQL.

## Mapping review checkpoint

Reviewer must select one exact FDC record per ingredient, verify species/preparation/state/edible portion, source/method/units and qualifiers. Only then set `status=APPROVED`, `reviewedBy`, `reviewedAt`, `equivalenceVerified=true`, `qualifiersVerified=true`, and resolve all issues with evidence. Do not set those fields merely to pass a validator. Re-run offline validation and hash the exact subset. Requirement/Plan/Implementation approval is not mapping approval or DB write authorization.

Actual staging coverage, publication of references, SQL/API/UI verification, backup and rollback execution remain conditional on separate Owner authorization. Candidate values are references, not measured cooked-dish nutrition or evidence of ingredient prices.

## Reference-estimate proposals (Requirement §8)

`reference-definitions.pending.json` binds the 10 exact Owner-selected records to the unchanged candidate manifest and records each source row/hash, canonical name, reference version, use conditions and separate **source / mapping / state** review. All decisions remain PENDING. `ESTIMATED_REFERENCE` describes the proposed use, not an approval or evidence of market-product equivalence. The five RAW/G candidates (white mushroom, mature carrot, cucumber with peel, whole scallion, red tomato) can be reviewed first; none is import-ready now. Water, soybean oil, salt, sugar and conditional regular calcium-sulfate tofu still need state/role/definition decisions. Mustard greens, pumpkin and rice vinegar remain unresolved.

`recipe-normalization.pending.json` contains **5 proposed new recipe versions / 18 line diffs**, independently bound to the two original recipe source files and original recipe content. Original quantities, units, steps and servings are unchanged. Proposed reference ingredient keys do not create ingredients or recipes. Water used to boil/steam is not automatically treated as consumed or excluded. Tofu use remains conditional. No proposal is sent to the existing nutrition-only writer.

`conversions.pending.json` has separate water/oil entries. The preserved SR archive's `food_portion.csv` has water record **93847: amount 1, modifier ml, gram_weight 1**, alongside cup/fl-oz observations. Its measure_unit_id is 9999 (undetermined); the modifier observation is **OBSERVED_NOT_APPROVED**, not an automatically reviewed density. Oil record 171411 has tablespoon/cup/teaspoon gram weights but no approved mL definition. Both `gramsPerMl` and approved `source` remain **NULL**. The table observations retain exact source archive hashes; they do not replace review, conditions or a unit definition. Do not infer water density for oil.

The pure offline helper can validate an explicitly reviewed product/version/conditions-bound mass/volume source. It distinguishes g/mL and g/L, rejects unrepresentable DECIMAL(18,6) results and never rounds to fit. Synthetic approved conversions exist only inside tests; no real conversion has been approved. Runtime density fallback is unchanged (absent), and no volume line has a gram proposal.

An eventual separately reviewed estimated import subset must declare `mappingBasis=ESTIMATED_REFERENCE` and carry a `referenceDefinition` with explicit source-record, estimated-mapping and state decisions, reviewer/time/evidence, conditions and exact source-record hash. Existing state/unit/qualifier checks remain mandatory. In that document, `equivalenceVerified` means suitability against the **explicit approved reference definition**, not every retail product or verified cooked-dish nutrition. It cannot replace the separate review decisions. Exact-reference legacy validation remains supported; a referenceDefinition cannot be smuggled into an exact-reference document. No such approved subset is generated here.

`permissionVerified` remains license permission only. COMPLETE/PARTIAL/UNKNOWN describe coverage, independently of source review and estimated mapping. The UI explicitly labels this distinction using existing response fields; no nutrition-quality field or schema/HTTP change is introduced.

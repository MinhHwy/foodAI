# Variant & nutrition catalog pipeline (HITL)

```
sources/nin/*.json        <- nin_search.py   (official Viện Dinh dưỡng online DB, public lookup endpoint)
sources/usda/*.zip        <- USDA FDC SR Legacy CSV 2018-04 (sha256 b8081729…6fd0, verified)
sources/fdc/*.json        <- fdc_search.py   (USDA FDC API, DEMO_KEY; FNDDS records)
        │
refresh_components.py  ──► nutrition-components.v1.json   (109 components, values copied by script, Atwater-checked)
variant-catalog.v1.json (variants, aliases, direct/recipe specs, assumptions)
        │
build_variant_catalog.py ─► variant-catalog.computed.v1.json + migrations/drafts/20261215_variant_catalog_{01_schema,02_seed,verify,rollback}.sql
```

Rules
- `direct` SAME_DISH (named dish in a primary table) → `VERIFIED`; `direct` PROXY → `ESTIMATED`; `recipe` → `ESTIMATED`.
- `verification_status = PRIMARY_SOURCE_VERIFIED` records provenance of the underlying ingredient/table values; it does **not** upgrade a recipe or proxy to `data_quality = VERIFIED`. The UI (`meal-review.js`) and backend (`NutritionPreviewService`, `DiaryNutritionSnapshot`) display `ESTIMATED` items as **"Ước tính"** (`unverified = true`) and never present estimated dishes as directly verified dish composition.
- Recipes record each ingredient (grams, state, per-100 g, source id), `finalEdibleGrams` (cooking water change) and assumptions.
- No spec ⇒ PENDING (NULL, never 0). "Khác" never has nutrition (generator + DB CHECK).
- Regenerate: `python -B refresh_components.py; python -B build_variant_catalog.py` (no network needed after evidence is stored).

Status 2026-12-15: 178 variants, 148 with nutrition (11 VERIFIED, 137 ESTIMATED), 30 PENDING (20 "Khác" + 10 regional/stylistic), 444 portions, all 20 base foods covered.
v1 secondary-web values were wrong for giò lụa (136 vs NIN 7069 = 205 kcal) and slightly off for bánh mì (249 vs NIN 1012 = 250); replaced.

# DATA-03B — original authored pilot

These four Vietnamese-style recipes were composed specifically for FoodAI at the user's request on 2026-11-16. They do not reproduce a third-party recipe text. Ingredient amounts, serving count and cooking instructions are original draft choices, not measured yields, a verified traditional standard or externally validated culinary instructions.

- Origin: `FoodAI AI-assisted draft; not kitchen-tested`.
- Local provenance identifier: `urn:foodai:authored:data03b:v1`. This is an identifier, not an external citation or a fetchable resource.
- Permission basis: explicit user authorization to prepare and use original recipes in this project (option B of DATA-03B).
- `USER_AUTHORIZED_ORIGINAL_DRAFT` is an internal rights-basis code, **not** a Creative Commons license or a legal determination of copyright ownership.
- `permission_verified=true` records that authorization; it does **not** mean the recipe has been cooked, reviewed by a chef or nutritionally verified.
- Verification: `STRUCTURE_REVIEWED_NOT_KITCHEN_TESTED`, recorded in the manifest. The SQL/API title and source name visibly retain the draft warning because DATA-02 has no separate culinary-verification column.
- Attribution: no external author or attribution requirement is claimed for these drafts. The existing Sa Pa recipe keeps its own CC BY attribution unchanged.

All four recipes propose two servings. Quantities are after preparation, before cooking; G and ML are retained without assumed densities or yield factors. Ordinary washing water is not an edible ingredient. The pumpkin recipe explicitly includes measured steaming water as a processing aid; do not claim complete edible nutrition until processing aids and retention are modeled. Cooking times are draft guidance, not a validated safety guarantee. Allergy and food-safety review is still needed before public food guidance.

No nutrition reference, ingredient price, USDA mapping, food/YOLO mapping or store inventory is fabricated. Missing nutrition and price remain UNKNOWN. Publication is limited to a clearly labeled staging pilot, not approval for a production catalog.

## Reproduce safely

From repository root, with the existing local Java/MySQL/Python environment:

```powershell
..\foodai-ai-service\venv\Scripts\python.exe -B Database/tests/data03b_validation.py
..\foodai-ai-service\venv\Scripts\python.exe -B Database/tools/data03b_catalog.py
# Explicit staging import only: guard + validation + private backup + transaction.
..\foodai-ai-service\venv\Scripts\python.exe -B Database/tools/data03b_catalog.py --apply
```

The tools reuse ignored local MySQL configuration without printing credentials. They are fixed to `127.0.0.1:3306/foodai_staging`. Backup/receipts are Git-ignored under `artifacts/data03b/`. Changed manifests after import require an explicit new version/review; existing identities with different content are rejected rather than overwritten. Never run against production or publish these drafts as kitchen-verified recipes.

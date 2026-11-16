# MVP AI integration contract

Spring sends the uploaded public HTTPS image URL to the configured `foodai.ai.base-url` (`FOODAI_AI_BASE_URL`), normally FastAPI `POST /predict`. See the corresponding AI repository implementation; start the actual service separately. No stub is enabled by the local launcher.

Model: `foodai-yolov8-v1`, detection task, 20 ordered class names as recorded in `Database/catalog/catalog-input.pending.json`. Historical `models/best.pt` SHA256: `5797fa2d2d35d6bab0f7d424e0c0435c0d1318a666339685d3d452506cbe1eb7`. The weights belong to the separate AI repository/artifact; this web repository does not bundle or modify them.

The response carries model version, item labels, confidence and normalized **center** bbox coordinates. Each bbox is either wholly absent or has positive width/height and edges inside the image. Keep the AI bbox rounding fix and matching Spring ingestion checks together. Raw labels map through `(model_version,class_label)`; never guess a food ID or silently equate broad labels with a specific recipe.

An AI confidence value is not measured accuracy. Low-confidence and incorrect predictions require user confirmation or catalog correction. No diary write is automatic. Unknown nutrition remains NULL and can still be saved for a published, confirmed food.

Pin the matching AI repository revision when creating the eventual checkpoint: its current bbox implementation/tests are still separate uncommitted work. Re-run real-service E2E after changing either side of the contract.

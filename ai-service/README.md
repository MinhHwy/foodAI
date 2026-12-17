# FoodAI AI Service (`ai-service`)

FastAPI Vietnamese base-food instance segmentation service using YOLOv8 (`models/foodai-yolov8-seg-v1.pt`) under FoodAI's Human-in-the-Loop (HITL) architecture.

## Model & Git LFS

- **Active Segmentation Artifact:** `models/foodai-yolov8-seg-v1.pt` (`23,871,988` bytes, `SHA-256: 4FE690E1116E20E9F3B29F83209C9C775F16DBACEC1A9BF85733EA2FFA5ED46D`, tracked via Git LFS `*.pt` in `.gitattributes`).
- **Contract / Model Version:** `foodai-yolov8-v1` (20 Vietnamese base food classes; returns base-food detections only while variants, portions, and nutrition are resolved by the Spring Boot Backend after user confirmation).
- Before running on a fresh clone, ensure Git LFS is installed and pull the model binary:
  ```powershell
  git lfs pull
  ```

## Local Setup & Startup

Run from `ai-service`:

```powershell
python -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --index-url https://download.pytorch.org/whl/cpu torch torchvision
python -m pip install -r requirements.txt
python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

## Endpoints

- `GET /` — Service status
- `GET /health` — Health check (`model_loaded`, `model_task`, `class_count`, `model_version`)
- `POST /predict` — Accepts approved image URL, returns base-food detections (`needsConfirmation=true`)
- `POST /predict-multipart` — Accepts direct `multipart/form-data` image upload from Backend local persistent storage fallback (protected by optional `X-API-Key`)

## Unit Tests

```powershell
python -m unittest discover -s tests -v
```

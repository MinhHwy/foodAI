# FoodAI AI Service (`foodai-ai-service`)

FastAPI Vietnamese food recognition service using YOLOv8 (`models/best.pt`).

## Model & Git LFS

- **Model artifact:** `models/best.pt` (~22.5 MB, tracked via Git LFS `*.pt` in `.gitattributes`).
- **Contract / model version:** `foodai-yolov8-v1` (see `../docs/mvp/AI-CONTRACT.md`).
- Before running on a fresh clone, ensure Git LFS is installed and pull the model binary:
  ```powershell
  git lfs pull
  ```

## Local Setup & Startup

Run from `foodAI/foodai-ai-service`:

```powershell
python -m venv venv
.\venv\Scripts\Activate.ps1
python -m pip install -r requirements.txt
python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

## Endpoints

- `GET /` — Service status
- `GET /health` — Health check (`model_loaded`, status)
- `POST /predict` — Accepts Cloudinary HTTPS image URL (`res.cloudinary.com`), returns normalized bounding boxes (`DECIMAL(7,6)` contract) and food class predictions.

## Unit Tests

```powershell
python -m unittest discover -s tests
```

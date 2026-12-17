import hmac
import os
from contextlib import asynccontextmanager
from io import BytesIO
from urllib.parse import urlparse

import httpx
from fastapi import FastAPI, File, Header, HTTPException, Request, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from PIL import Image

from app.bbox import normalized_bbox
from app.model_loader import load_model, resolve_model_path
from app.predictor import predict_food
from app.schemas import PredictRequest, PredictResponse, RecognitionResponse

ALLOWED_IMAGE_TYPES = {"image/jpeg", "image/jpg", "image/png", "image/webp"}
MAX_IMAGE_BYTES = 10 * 1024 * 1024
DEFAULT_CONFIDENCE = float(os.getenv("FOODAI_CONF_THRESHOLD", "0.25"))


def _model_version() -> str:
    return os.getenv("FOODAI_MODEL_VERSION", "foodai-yolov8-v1")


def _check_optional_api_key(x_api_key: str | None) -> None:
    """Enforce X-API-Key only when configured via FOODAI_AI_API_KEY or API_KEY."""
    expected = os.getenv("FOODAI_AI_API_KEY") or os.getenv("API_KEY")
    if not expected:
        return
    if not x_api_key or not hmac.compare_digest(x_api_key, expected):
        raise HTTPException(status_code=401, detail="Invalid or missing X-API-Key")


def _to_predict_response(model, image_bytes: bytes, confidence: float = DEFAULT_CONFIDENCE) -> dict:
    image = Image.open(BytesIO(image_bytes)).convert("RGB")
    image_width, image_height = image.size

    predictions = predict_food(
        model=model,
        image_bytes=image_bytes,
        confidence=confidence,
    )

    results = []
    for item in predictions:
        box = item["bounding_box"]
        # HITL contract: AI returns base food label, confidence, and normalized bbox only;
        # calories, grams, and variants are never authoritative from AI.
        results.append({
            "label": item["food_name"],
            "confidence": item["confidence"],
            "estimatedGrams": None,
            "needsConfirmation": True,
            **normalized_bbox(box, image_width, image_height),
        })

    return {
        "modelVersion": _model_version(),
        "predictions": results,
    }


@asynccontextmanager
async def lifespan(app: FastAPI):
    resolved = resolve_model_path()
    app.state.model = load_model(resolved)
    app.state.model_path = str(resolved)
    yield
    app.state.model = None


app = FastAPI(
    title="FoodAI AI Service",
    description="Vietnamese Food Recognition API using YOLOv8 (HITL base-food detection)",
    version="1.0.0",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.get("/")
def home():
    return {
        "message": "Welcome to FoodAI AI Service",
        "status": "running",
    }


@app.get("/health")
def health(request: Request):
    model = getattr(request.app.state, "model", None)
    names = getattr(model, "names", None)
    return {
        "success": True,
        "message": "FoodAI AI Service is healthy",
        "model_loaded": model is not None,
        "model_version": _model_version(),
        "model_task": getattr(model, "task", None),
        "model_path": getattr(request.app.state, "model_path", None),
        "class_count": len(names) if names is not None else 0,
    }


async def _read_upload(file: UploadFile) -> bytes:
    if file.content_type not in ALLOWED_IMAGE_TYPES:
        raise HTTPException(
            status_code=400,
            detail="Only JPEG, PNG and WEBP images are supported",
        )
    image_bytes = await file.read()
    if not image_bytes:
        raise HTTPException(status_code=400, detail="Image file is empty")
    if len(image_bytes) > MAX_IMAGE_BYTES:
        raise HTTPException(status_code=413, detail="Image size must not exceed 10 MB")
    return image_bytes


@app.post("/api/v1/recognize", response_model=RecognitionResponse)
async def recognize_food(
    request: Request,
    file: UploadFile = File(...),
    x_api_key: str | None = Header(None),
):
    _check_optional_api_key(x_api_key)
    try:
        image_bytes = await _read_upload(file)
        predictions = predict_food(
            model=request.app.state.model,
            image_bytes=image_bytes,
            confidence=DEFAULT_CONFIDENCE,
        )
        return {
            "success": True,
            "total_detections": len(predictions),
            "predictions": predictions,
        }
    except HTTPException:
        raise
    except Exception as error:
        raise HTTPException(status_code=500, detail=f"Food recognition failed: {str(error)}")
    finally:
        await file.close()


@app.post("/predict-multipart", response_model=PredictResponse)
async def predict_multipart(
    request: Request,
    file: UploadFile = File(...),
    x_api_key: str | None = Header(None),
):
    _check_optional_api_key(x_api_key)
    try:
        image_bytes = await _read_upload(file)
        return _to_predict_response(request.app.state.model, image_bytes)
    except HTTPException:
        raise
    except Exception as error:
        raise HTTPException(status_code=500, detail=f"Prediction failed: {str(error)}")
    finally:
        await file.close()


@app.post("/predict", response_model=PredictResponse)
async def predict_from_url(
    data: PredictRequest,
    request: Request,
    x_api_key: str | None = Header(None),
):
    _check_optional_api_key(x_api_key)
    try:
        parsed_url = urlparse(data.imageUrl)
        if parsed_url.scheme != "https":
            raise HTTPException(status_code=400, detail="Image URL must use HTTPS")
        if parsed_url.hostname != "res.cloudinary.com":
            raise HTTPException(status_code=400, detail="Only Cloudinary image URLs are supported")

        async with httpx.AsyncClient(timeout=20.0, follow_redirects=False) as client:
            response = await client.get(data.imageUrl)
            response.raise_for_status()
            image_bytes = response.content

        if not image_bytes:
            raise HTTPException(status_code=400, detail="Image is empty")
        if len(image_bytes) > MAX_IMAGE_BYTES:
            raise HTTPException(status_code=413, detail="Image size must not exceed 10 MB")

        return _to_predict_response(request.app.state.model, image_bytes)
    except HTTPException:
        raise
    except httpx.HTTPError as error:
        raise HTTPException(status_code=502, detail=f"Cannot download image: {str(error)}")
    except Exception as error:
        raise HTTPException(status_code=500, detail=f"Prediction failed: {str(error)}")

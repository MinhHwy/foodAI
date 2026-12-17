import os
from threading import Lock
from urllib.parse import urlparse
from io import BytesIO

import httpx
from PIL import Image, ImageOps

from app.schemas import (
    RecognitionResponse,
    PredictRequest,
    PredictResponse
)
from contextlib import asynccontextmanager

from fastapi import FastAPI, UploadFile, File, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware

from app.model_loader import MODEL_PATH, load_model
from app.demo_v2 import SCANNER_VERSION, VERSION, load_demo, load_scanner, predict_demo, scanner_predictions
from app.predictor import predict_food
from app.bbox import normalized_bbox
from starlette.concurrency import run_in_threadpool



@asynccontextmanager
async def lifespan(app: FastAPI):
    version = os.getenv("FOODAI_MODEL_VERSION", "foodai-yolov8-v1")
    if version not in ("foodai-yolov8-v1", VERSION, SCANNER_VERSION):
        raise ValueError("Unsupported FOODAI_MODEL_VERSION")
    app.state.version = version
    app.state.demo = load_demo(MODEL_PATH.parent) if app.state.version == VERSION else None
    app.state.scanner = load_scanner() if app.state.version == SCANNER_VERSION else None
    app.state.model = app.state.scanner.old if app.state.scanner is not None else load_model()

    try:
        yield
    finally:
        app.state.model = None
        app.state.scanner = None
        app.state.demo = None
        del app.state.version


app = FastAPI(
    title="FoodAI AI Service",
    description="Vietnamese Food Recognition API using YOLOv8",
    version="1.0.0",
    lifespan=lifespan
)


# The scanner and the legacy upload endpoint use the same stateful YOLO instance.
_inference_lock = Lock()


def _upload_predictions(model, image_bytes):
    with _inference_lock:
        return predict_food(model=model, image_bytes=image_bytes, confidence=0.25)


def _scan(scanner, image_bytes):
    try:
        image = scanner.decode(image_bytes)
    except ValueError:
        raise HTTPException(status_code=400, detail="Invalid image or unsupported size") from None
    with _inference_lock:
        return scanner_predictions(scanner(image, "auto"))


# CORS: cho phép Frontend truy cập API
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"]
)


@app.get("/")
def home():
    return {
        "message": "Welcome to FoodAI AI Service",
        "status": "running"
    }


@app.get("/health")
def health(request: Request):
    scanner = request.app.state.scanner
    result = {
        "success": True,
        "message": "FoodAI AI Service is healthy",
        "model_loaded": request.app.state.model is not None,
        "model_version": getattr(request.app.state, "version", "foodai-yolov8-v1")
    }
    if scanner is not None:
        result["expert_loaded"] = scanner.expert is not None
    return result


@app.post(
    "/api/v1/recognize",
    response_model=RecognitionResponse
)
async def recognize_food(
    request: Request,
    file: UploadFile = File(...)
):
    # Kiểm tra định dạng file
    allowed_types = ["image/jpeg", "image/png", "image/webp"]

    if file.content_type not in allowed_types:
        raise HTTPException(
            status_code=400,
            detail="Only JPEG, PNG and WEBP images are supported"
        )

    try:
        # Đọc dữ liệu ảnh
        image_bytes = await file.read()

        if not image_bytes:
            raise HTTPException(
                status_code=400,
                detail="Image file is empty"
            )

        if len(image_bytes) > 10 * 1024 * 1024:
            raise HTTPException(
                status_code=413,
                detail="Image size must not exceed 10 MB"
            )

        # Gọi model YOLO để nhận diện
        predictions = await run_in_threadpool(_upload_predictions, request.app.state.model, image_bytes)

        return {
            "success": True,
            "total_detections": len(predictions),
            "predictions": predictions
        }

    except HTTPException:
        raise

    except Exception as error:
        raise HTTPException(
            status_code=500,
            detail=f"Food recognition failed: {str(error)}"
        )

    finally:
        await file.close()


@app.post(
    "/predict",
    response_model=PredictResponse
)
async def predict_from_url(
    data: PredictRequest,
    request: Request
):
    try:
        version = getattr(request.app.state, "version", "foodai-yolov8-v1")
        # Kiểm tra URL ảnh
        parsed_url = urlparse(data.imageUrl)

        if parsed_url.scheme != "https":
            raise HTTPException(
                status_code=400,
                detail="Image URL must use HTTPS"
            )

        if parsed_url.hostname != "res.cloudinary.com":
            raise HTTPException(
                status_code=400,
                detail="Only Cloudinary image URLs are supported"
            )

        # Tải ảnh từ Cloudinary
        async with httpx.AsyncClient(
            timeout=20.0,
            follow_redirects=False
        ) as client:

            response = await client.get(data.imageUrl)

            response.raise_for_status()

            image_bytes = response.content

        # Kiểm tra kích thước
        if not image_bytes:
            raise HTTPException(
                status_code=400,
                detail="Image is empty"
            )

        if len(image_bytes) > 10 * 1024 * 1024:
            raise HTTPException(
                status_code=400 if version == VERSION else 413,
                detail="Image size must not exceed 10 MB"
            )

        if version == SCANNER_VERSION:
            rows = await run_in_threadpool(_scan, request.app.state.scanner, image_bytes)
            return {"modelVersion": version, "predictions": rows}

        if version == VERSION:
            image = ImageOps.exif_transpose(Image.open(BytesIO(image_bytes))).convert("RGB")
            return {"modelVersion": version,
                    "predictions": predict_demo(image, *request.app.state.demo)}

        # Đọc kích thước ảnh
        image = Image.open(BytesIO(image_bytes)).convert("RGB")
        image_width, image_height = image.size

        # Chạy YOLO
        predictions = await run_in_threadpool(_upload_predictions, request.app.state.model, image_bytes)

        results = []

        for item in predictions:
            box = item["bounding_box"]

            # Chuyển bounding box pixel sang tọa độ chuẩn hóa
            results.append({
                "label": item["food_name"],
                "confidence": item["confidence"],
                "estimatedGrams": None,

                # Tọa độ tâm bounding box
                **normalized_bbox(box, image_width, image_height)
            })

        return {
            "modelVersion": version,
            "predictions": results
        }

    except HTTPException:
        raise

    except httpx.HTTPError as error:
        raise HTTPException(
            status_code=502,
            detail=f"Cannot download image: {str(error)}"
        )

    except Exception as error:
        raise HTTPException(
            status_code=500,
            detail=f"Prediction failed: {str(error)}"
        )

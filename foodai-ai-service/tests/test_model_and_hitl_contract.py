"""Focused unit tests for HITL model loader, multi-instance predictor, and FastAPI contract."""
import os
import tempfile
import unittest
from io import BytesIO
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import AsyncMock, patch

import httpx
from fastapi.testclient import TestClient
from PIL import Image

from app.main import app
from app.model_loader import (
    DEFAULT_MODEL_PATH,
    EXPECTED_CLASS_MAP,
    load_model,
    resolve_model_path,
    validate_loaded_model,
)
from app.predictor import predict_food


class _Scalar:
    def __init__(self, v):
        self._v = v

    def item(self):
        return self._v


class _Tensor:
    def __init__(self, values):
        self._values = values

    def tolist(self):
        return list(self._values)


class _FakeBox:
    def __init__(self, cls_id, conf, xyxy):
        self.cls = [_Scalar(cls_id)]
        self.conf = [_Scalar(conf)]
        self.xyxy = [_Tensor(xyxy)]


class _FakeModel:
    def __init__(self, task="segment", names=None, results=None):
        self.task = task
        self.names = EXPECTED_CLASS_MAP.copy() if names is None else names
        self._results = results or []

    def predict(self, source, conf=0.25, verbose=False):
        return self._results


def _png_bytes(w=640, h=480):
    buf = BytesIO()
    Image.new("RGB", (w, h), "white").save(buf, format="PNG")
    return buf.getvalue()


class ModelLoaderTests(unittest.TestCase):
    def test_resolve_model_path_default_and_env_override(self):
        with patch.dict(os.environ, {}, clear=False):
            os.environ.pop("FOODAI_MODEL_PATH", None)
            self.assertEqual(resolve_model_path(), DEFAULT_MODEL_PATH)

        target = Path(tempfile.gettempdir()) / "foodai-custom-yolov8-seg-v1.pt"
        with patch.dict(os.environ, {"FOODAI_MODEL_PATH": str(target)}):
            self.assertEqual(resolve_model_path(), target)

    def test_missing_model_raises_before_yolo_no_silent_download(self):
        missing = Path(tempfile.gettempdir()) / "does_not_exist_foodai_model.pt"
        with patch("app.model_loader.YOLO") as yolo_ctor:
            with self.assertRaises(FileNotFoundError):
                load_model(missing)
            yolo_ctor.assert_not_called()

    def test_validate_accepts_detect_and_segment_rejects_bad_task_or_classes(self):
        p = Path("models/best.pt")
        for task in ("detect", "segment"):
            meta = validate_loaded_model(_FakeModel(task=task), p)
            self.assertEqual(meta["task"], task)
            self.assertEqual(meta["class_count"], 20)

        with self.assertRaises(ValueError):
            validate_loaded_model(_FakeModel(task="classify"), p)

        renamed = EXPECTED_CLASS_MAP.copy()
        renamed[1] = "banh_canh"  # must not silently rename model label
        with self.assertRaises(ValueError):
            validate_loaded_model(_FakeModel(task="segment", names=renamed), p)

        extra = EXPECTED_CLASS_MAP.copy()
        extra[20] = "plate"
        with self.assertRaises(ValueError):
            validate_loaded_model(_FakeModel(task="segment", names=extra), p)


class PredictorMultiInstanceTests(unittest.TestCase):
    def test_preserves_duplicate_classes_and_handles_segmentation_masks(self):
        fake_res = SimpleNamespace(
            names=EXPECTED_CLASS_MAP,
            boxes=[
                _FakeBox(4, 0.91, [10.0, 20.0, 200.0, 220.0]),
                _FakeBox(4, 0.84, [250.0, 30.0, 640.5, 480.2]),  # second banh_mi + slight float overhang
                _FakeBox(17, 0.77, [50.0, 240.0, 300.0, 460.0]),
            ],
            masks=SimpleNamespace(data=[object(), object(), object()]),
        )
        preds = predict_food(_FakeModel(task="segment", results=[fake_res]), _png_bytes(640, 480))
        self.assertEqual(len(preds), 3)
        self.assertEqual([p["food_name"] for p in preds], ["banh_mi", "banh_mi", "pho_bo"])
        self.assertEqual([p["class_id"] for p in preds], [4, 4, 17])
        self.assertTrue(all(p["has_mask"] for p in preds))
        # Clamped to image bounds (640, 480)
        self.assertEqual(preds[1]["bounding_box"]["x2"], 640.0)
        self.assertEqual(preds[1]["bounding_box"]["y2"], 480.0)

    def test_cross_class_duplicate_on_same_region_keeps_higher_confidence(self):
        fake_res = SimpleNamespace(
            names=EXPECTED_CLASS_MAP,
            boxes=[
                _FakeBox(11, 0.72, [100.0, 100.0, 300.0, 300.0]),  # com_tam (higher conf)
                _FakeBox(4, 0.48, [105.0, 102.0, 298.0, 295.0]),   # banh_mi (IoU ~ 0.92, suppressed)
                _FakeBox(17, 0.65, [350.0, 100.0, 550.0, 300.0]),  # pho_bo (separate region, kept)
            ],
            masks=None,
        )
        preds = predict_food(_FakeModel(task="segment", results=[fake_res]), _png_bytes(640, 480))
        self.assertEqual([p["food_name"] for p in preds], ["com_tam", "pho_bo"])

    def test_same_class_separate_portions_are_never_merged(self):
        fake_res = SimpleNamespace(
            names=EXPECTED_CLASS_MAP,
            boxes=[
                _FakeBox(17, 0.80, [20.0, 100.0, 260.0, 340.0]),
                _FakeBox(17, 0.75, [340.0, 100.0, 580.0, 340.0]),
            ],
            masks=None,
        )
        preds = predict_food(_FakeModel(task="segment", results=[fake_res]), _png_bytes(640, 480))
        self.assertEqual(len(preds), 2)
        self.assertEqual([p["food_name"] for p in preds], ["pho_bo", "pho_bo"])


class HitlHttpContractTests(unittest.TestCase):
    def setUp(self):
        app.state.model = _FakeModel(task="segment")
        app.state.model_path = "seg_v1/weights/best.pt"
        self.client = TestClient(app)

    def tearDown(self):
        self.client.close()
        del app.state.model
        if hasattr(app.state, "model_path"):
            del app.state.model_path

    def test_health_reports_model_metadata_without_secrets(self):
        res = self.client.get("/health")
        self.assertEqual(res.status_code, 200)
        body = res.json()
        self.assertTrue(body["model_loaded"])
        self.assertEqual(body["model_task"], "segment")
        self.assertEqual(body["class_count"], 20)
        self.assertEqual(body["model_version"], "foodai-yolov8-v1")

    def test_predict_and_multipart_preserve_duplicate_instances_and_hitl_fields(self):
        stub_preds = [
            {"food_name": "banh_mi", "class_id": 4, "confidence": 0.9,
             "bounding_box": {"x1": 10.0, "y1": 10.0, "x2": 200.0, "y2": 200.0}, "has_mask": True},
            {"food_name": "banh_mi", "class_id": 4, "confidence": 0.82,
             "bounding_box": {"x1": 220.0, "y1": 10.0, "x2": 420.0, "y2": 200.0}, "has_mask": True},
        ]
        png = _png_bytes(640, 480)
        image_url = "https://res.cloudinary.com/demo/banh_mi_two.png"
        http_resp = httpx.Response(200, content=png, request=httpx.Request("GET", image_url))

        with patch("app.main.predict_food", return_value=stub_preds), \
             patch("app.main.httpx.AsyncClient") as download:
            download.return_value.__aenter__.return_value.get = AsyncMock(return_value=http_resp)
            r1 = self.client.post("/predict", json={"sessionId": 99, "imageUrl": image_url})
            r2 = self.client.post("/predict-multipart", files={"file": ("test.png", png, "image/png")})

        for r in (r1, r2):
            self.assertEqual(r.status_code, 200)
            data = r.json()
            self.assertEqual(data["modelVersion"], "foodai-yolov8-v1")
            self.assertEqual(len(data["predictions"]), 2)
            for item in data["predictions"]:
                self.assertEqual(item["label"], "banh_mi")
                self.assertIsNone(item["estimatedGrams"])
                self.assertIsNone(item["kcalEstimate"])
                self.assertIsNone(item["variant"])
                self.assertTrue(item["needsConfirmation"])

    def test_optional_api_key_enforced_when_configured(self):
        with patch.dict(os.environ, {"FOODAI_AI_API_KEY": "test-only-key-value"}):
            r_missing = self.client.post("/predict", json={"sessionId": 1, "imageUrl": "https://res.cloudinary.com/a.png"})
            self.assertEqual(r_missing.status_code, 401)
            r_wrong = self.client.post(
                "/predict",
                headers={"X-API-Key": "wrong"},
                json={"sessionId": 1, "imageUrl": "https://res.cloudinary.com/a.png"},
            )
            self.assertEqual(r_wrong.status_code, 401)

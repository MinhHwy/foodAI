import hashlib
import os
from pathlib import Path
from ultralytics import YOLO

BASE_DIR = Path(__file__).resolve().parent.parent
DEFAULT_MODEL_PATH = BASE_DIR / "models" / "foodai-yolov8-seg-v1.pt"
# Kept for backward compatibility with any caller importing MODEL_PATH directly.
MODEL_PATH = DEFAULT_MODEL_PATH

ALLOWED_TASKS = ("detect", "segment")

# Exact 20-class mapping matching model_food_classes(model_version='foodai-yolov8-v1').
EXPECTED_CLASS_MAP: dict[int, str] = {
    0: "banh_bao",
    1: "banh_can",
    2: "banh_cuon",
    3: "banh_khot",
    4: "banh_mi",
    5: "banh_xeo",
    6: "bun_bo",
    7: "bun_cha",
    8: "ca_chien",
    9: "chao_long",
    10: "com_ga",
    11: "com_tam",
    12: "ga_nuong",
    13: "ga_ran",
    14: "goi_cuon",
    15: "mi_quang",
    16: "nem_nuong",
    17: "pho_bo",
    18: "thit_kho_trung",
    19: "xoi_man",
}


def resolve_model_path(override: str | Path | None = None) -> Path:
    """Resolve model path from override, FOODAI_MODEL_PATH env var, or default repository path."""
    raw = str(override).strip() if override is not None else os.getenv("FOODAI_MODEL_PATH", "").strip()
    path = Path(raw) if raw else DEFAULT_MODEL_PATH
    if not path.is_absolute():
        path = (BASE_DIR / path).resolve()
    return path


def validate_loaded_model(model, model_path: Path) -> dict:
    """Validate task (detect/segment) and exact 20-class mapping. Returns read-only metadata."""
    task = getattr(model, "task", None)
    if task not in ALLOWED_TASKS:
        raise ValueError(
            f"Unsupported YOLO model task '{task}' for {model_path}; expected one of {ALLOWED_TASKS}."
        )

    raw_names = getattr(model, "names", None)
    if isinstance(raw_names, list):
        actual_map = {idx: str(name) for idx, name in enumerate(raw_names)}
    elif isinstance(raw_names, dict):
        actual_map = {int(k): str(v) for k, v in raw_names.items()}
    else:
        raise ValueError(f"Model {model_path} exposes invalid class names metadata: {type(raw_names).__name__}")

    if actual_map != EXPECTED_CLASS_MAP:
        raise ValueError(
            f"Model class mapping mismatch for {model_path}: expected 20 FoodAI classes, "
            f"got {len(actual_map)} classes ({actual_map})."
        )

    return {
        "model_path": str(model_path),
        "task": task,
        "class_count": len(actual_map),
    }


def load_model(model_path: str | Path | None = None):
    """Load and validate the local YOLOv8 model. Never silently downloads remote weights."""
    resolved = resolve_model_path(model_path)

    # Check existence BEFORE invoking YOLO() so Ultralytics never attempts a remote download.
    if not resolved.exists() or not resolved.is_file():
        raise FileNotFoundError(f"FoodAI YOLO model file not found: {resolved}")

    expected_sha256 = os.getenv("FOODAI_EXPECTED_MODEL_SHA256", "").strip().upper()
    if expected_sha256:
        hasher = hashlib.sha256()
        with resolved.open("rb") as fh:
            for chunk in iter(lambda: fh.read(1024 * 1024), b""):
                hasher.update(chunk)
        actual_sha256 = hasher.hexdigest().upper()
        if actual_sha256 != expected_sha256:
            raise ValueError(
                f"Model SHA-256 mismatch for {resolved}: expected {expected_sha256}, got {actual_sha256}"
            )

    model = YOLO(str(resolved))
    meta = validate_loaded_model(model, resolved)
    print(f"FoodAI YOLO model loaded successfully (task={meta['task']}, classes={meta['class_count']}, path={resolved.name})")
    return model

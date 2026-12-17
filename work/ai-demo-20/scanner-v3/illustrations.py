"""Compatibility imports for standalone Scanner V3.1 checks."""

import _service  # noqa: F401
from app.scanner_v31.illustrations import (
    LABELS,
    NAMES,
    classify,
    drawing_regions,
    model,
    predict_scores,
    scan_drawing,
)

__all__ = [
    "LABELS",
    "NAMES",
    "classify",
    "drawing_regions",
    "model",
    "predict_scores",
    "scan_drawing",
]

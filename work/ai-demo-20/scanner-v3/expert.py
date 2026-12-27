"""Compatibility imports for standalone Scanner V3.1 checks."""

import _service  # noqa: F401
from app.scanner_v31.expert import LABELS, MODEL, SHA256, Expert

__all__ = ["LABELS", "MODEL", "SHA256", "Expert"]

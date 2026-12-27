"""Compatibility imports for standalone Scanner V3.1 checks."""

import _service  # noqa: F401
from app.scanner_v31.layout import find_plates, is_tray, small_bowls

__all__ = ["find_plates", "is_tray", "small_bowls"]

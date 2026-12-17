"""Compatibility imports for standalone Scanner V3.1 checks."""

import _service  # noqa: F401
from app.scanner_v31.inclined import inclined_plates

__all__ = ["inclined_plates"]

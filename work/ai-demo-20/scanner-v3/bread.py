"""Compatibility imports for standalone Scanner V3.1 checks."""

import _service  # noqa: F401
from app.scanner_v31.bread import refine_bread

__all__ = ["refine_bread"]

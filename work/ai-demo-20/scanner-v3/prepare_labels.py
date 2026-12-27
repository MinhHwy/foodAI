"""Compatibility imports for standalone Scanner V3.1 checks."""

import _service  # noqa: F401
from app.scanner_v31.prepare_labels import VISION, VOCAB, build, download, main, root

__all__ = ["VISION", "VOCAB", "build", "download", "main", "root"]

if __name__ == "__main__":
    main()

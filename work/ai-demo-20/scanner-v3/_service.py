"""Add the local AI service to the import path for standalone QA scripts."""

import os
import sys
from pathlib import Path

SERVICE = Path(__file__).resolve().parents[3] / "foodai-ai-service"
sys.path.insert(0, str(SERVICE))
os.environ.setdefault("YOLO_OFFLINE", "true")

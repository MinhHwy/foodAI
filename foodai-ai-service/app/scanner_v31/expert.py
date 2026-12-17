"""Optional detector for whole trays, pinned to one export. See EXPERT.md."""

import os
from hashlib import sha256

import cv2
import numpy as np

from . import MODEL_DIR

MODEL = MODEL_DIR / "fooddetector.onnx"
SHA256 = "6e8ee58d4a05ee5a785dc5377727ab0835404a3c9c8d649acc9e37403ef018e9"
# The embedded export vocabulary differs from the repository's current README.
LABELS = [
    "banh_canh",
    "banh_chung",
    "banh_cuon",
    "banh_khot",
    "banh_mi",
    "banh_trang",
    "banh_trang_tron",
    "banh_xeo",
    "bo_kho",
    "bo_la_lot",
    "bong_cai",
    "bun",
    "bun_bo_hue",
    "bun_cha",
    "bun_dau",
    "bun_mam",
    "bun_rieu",
    "ca",
    "ca_chua",
    "ca_phao",
    "ca_rot",
    "canh",
    "cha",
    "cha_gio",
    "chanh",
    "com",
    "com_tam",
    "human",
    "cu_kieu",
    "cua",
    "dau_hu",
    "dua_chua",
    "dua_leo",
    "goi_cuon",
    "hamburger",
    "heo_quay",
    "hu_tieu",
    "kho_qua_thit",
    "khoai_tay_chien",
    "lau",
    "long_heo",
    "mi",
    "muc",
    "nam",
    "oc",
    "ot_chuong",
    "pho",
    "pho_mai",
    "rau",
    "salad",
    "thit_bo",
    "thit_ga",
    "thit_heo",
    "thit_kho",
    "thit_nuong",
    "tom",
    "trung",
    "xoi",
]


class Expert:
    def __init__(self):
        data = MODEL.read_bytes()
        if sha256(data).hexdigest() != SHA256:
            raise ValueError("Unexpected FoodDetector ONNX checksum")
        self.session = None
        if os.getenv("FOODAI_ORT", "1") == "1":
            try:
                import onnxruntime as ort

                options = ort.SessionOptions()
                options.intra_op_num_threads = 3
                options.add_session_config_entry("session.intra_op.allow_spinning", "0")
                self.session = ort.InferenceSession(
                    data, options, providers=["CPUExecutionProvider"]
                )
            except (ImportError, OSError, RuntimeError, ValueError) as exc:
                print("Using OpenCV for FoodDetector:", exc)
        if self.session is None:
            self.net = cv2.dnn.readNetFromONNX(np.frombuffer(data, dtype=np.uint8))

    def predict(self, image):
        """Caller serializes access. PIL RGB in, absolute image coordinates out."""
        w, h = image.size
        scale = 640 / max(w, h)
        rw, rh = max(1, round(w * scale)), max(1, round(h * scale))
        x, y = (640 - rw) // 2, (640 - rh) // 2
        padded = np.full((640, 640, 3), 114, np.uint8)
        padded[y : y + rh, x : x + rw] = cv2.resize(np.asarray(image), (rw, rh))
        blob = cv2.dnn.blobFromImage(padded, 1 / 255)
        if getattr(self, "session", None) is not None:
            output = self.session.run(None, {"images": blob.astype(np.float16)})[0]
        else:
            self.net.setInput(blob)
            output = self.net.forward()
        result = []
        for *coords, score, idx in output[0]:
            if not (0.35 <= float(score) <= 1 and 0 <= idx < len(LABELS)) or idx == 27:
                continue
            box = [
                max(0, min(limit, round((float(c) - pad) * limit / n)))
                for c, pad, limit, n in zip(
                    coords, (x, y) * 2, (w, h) * 2, (rw, rh) * 2
                )
            ]
            if box[0] < box[2] and box[1] < box[3]:
                result.append(
                    {
                        "label": LABELS[int(idx)],
                        "score": round(float(score), 5),
                        "box": box,
                    }
                )
        return result

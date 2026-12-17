"""Standalone evaluation UI using the exact inference code loaded by FastAPI."""

import hashlib
from collections import OrderedDict
from pathlib import Path
from threading import Lock
from typing import Literal

import uvicorn
from _service import SERVICE
from app.demo_v2 import load_candidate
from app.scanner_v31.layout import find_plates
from app.scanner_v31.scanner import (
    Scanner,
    auto_regions,
    decode,
    match_region,
    merge,
    project,
    separate_objects,
    supports_multiple,
    vessel_card,
)
from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import FileResponse
from starlette.concurrency import run_in_threadpool
from starlette.middleware.trustedhost import TrustedHostMiddleware

__all__ = [
    "SERVICE",
    "Scanner",
    "auto_regions",
    "create_app",
    "decode",
    "find_plates",
    "load_candidate",
    "match_region",
    "merge",
    "project",
    "separate_objects",
    "supports_multiple",
    "vessel_card",
]
HERE = Path(__file__).resolve().parent
LIMIT = 10 * 1024 * 1024


def create_app(predict):
    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
    app.add_middleware(
        TrustedHostMiddleware, allowed_hosts=["127.0.0.1", "localhost", "testserver"]
    )
    cache = OrderedDict()
    lock = Lock()
    cache_lock = Lock()

    def lookup(key):
        with cache_lock:
            if key in cache:
                cache.move_to_end(key)
                return dict(cache[key], cached=True)

    @app.get("/")
    def home():
        return FileResponse(HERE / "index.html", headers={"Cache-Control": "no-store"})

    def run(data, mode, roi, refresh):
        # This cache lives only as long as this fixed pair of model instances.
        key = (mode, roi, hashlib.sha256(data).digest())
        if not refresh and (hit := lookup(key)):
            return hit
        with lock:
            if not refresh and (hit := lookup(key)):
                return hit
            try:
                image = decode(data)
            except ValueError:
                raise HTTPException(
                    400, "Ảnh hỏng hoặc kích thước không hỗ trợ."
                ) from None
            if roi is not None:
                try:
                    x, y, r, b = map(int, roi.split(","))
                    if not (
                        0 <= x < r <= image.width
                        and 0 <= y < b <= image.height
                        and min(r - x, b - y) >= 16
                    ):
                        raise ValueError
                except ValueError:
                    raise HTTPException(422, "Vùng quét không hợp lệ.") from None
                result = predict(
                    image,
                    "drawing" if mode == "drawing" else "single",
                    roi=[x, y, r, b],
                )
            else:
                result = predict(image, mode)
            with cache_lock:
                cache[key] = result
                cache.move_to_end(key)
                if len(cache) > 32:
                    cache.popitem(last=False)
            return dict(result, cached=False)

    @app.post("/scan")
    async def scan(
        request: Request,
        mode: Literal["auto", "tray", "single", "drawing"] = "auto",
        roi: str | None = None,
        refresh: bool = False,
    ):
        if request.headers.get("x-foodai") != "scanner":
            raise HTTPException(403)
        data = bytearray()
        async for chunk in request.stream():
            if len(data) + len(chunk) > LIMIT:
                raise HTTPException(413, "Ảnh vượt 10 MB.")
            data.extend(chunk)
        return await run_in_threadpool(run, data, mode, roi, refresh)

    return app


if __name__ == "__main__":
    uvicorn.run(
        create_app(Scanner()), host="127.0.0.1", port=8003, limit_concurrency=16
    )

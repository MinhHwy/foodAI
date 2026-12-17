# CPU-clean YOLOv8 Segmentation Inference Image (No CUDA bloat)
FROM python:3.11-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    YOLO_CONFIG_DIR=/tmp/Ultralytics \
    OMP_NUM_THREADS=2 \
    MKL_NUM_THREADS=2 \
    OPENBLAS_NUM_THREADS=2 \
    FOODAI_MODEL_PATH=/app/models/foodai-yolov8-seg-v1.pt \
    FOODAI_EXPECTED_MODEL_SHA256=4FE690E1116E20E9F3B29F83209C9C775F16DBACEC1A9BF85733EA2FFA5ED46D

RUN apt-get update \
    && apt-get install -y --no-install-recommends libglib2.0-0 libgl1 \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd -r foodai && useradd -r -g foodai -m foodai

WORKDIR /app

# Install CPU-only PyTorch & headless OpenCV first to avoid ~3.5 GB CUDA/X11 wheels
COPY requirements.txt ./
RUN pip install --index-url https://download.pytorch.org/whl/cpu torch torchvision \
    && pip install -r requirements.txt \
    && pip uninstall -y opencv-python opencv-python-headless \
    && pip install --no-deps opencv-python-headless

COPY app ./app
COPY models/foodai-yolov8-seg-v1.pt ./models/foodai-yolov8-seg-v1.pt

# Fail build immediately if Git LFS pointer was not pulled or weights checksum mismatches
RUN python -c "import hashlib, os, pathlib, sys; p = pathlib.Path('/app/models/foodai-yolov8-seg-v1.pt'); \
    b = p.read_bytes(); \
    sys.exit('ERROR: Git LFS pointer detected! Run `git lfs pull` before `docker compose up --build`.') if b.startswith(b'version https://git-lfs.github.com') else None; \
    h = hashlib.sha256(b).hexdigest().upper(); \
    exp = os.environ['FOODAI_EXPECTED_MODEL_SHA256'].upper(); \
    assert h == exp, f'Model SHA-256 mismatch: expected {exp}, got {h}'; \
    print('Verified YOLOv8 segmentation weights SHA-256:', h)"

RUN chown -R foodai:foodai /app
USER foodai

EXPOSE 8000

HEALTHCHECK --interval=10s --timeout=5s --start-period=25s --retries=8 \
    CMD python -c "import urllib.request, json; r = json.loads(urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=4).read()); assert r.get('model_loaded') is True and r.get('class_count') == 20" || exit 1

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1"]

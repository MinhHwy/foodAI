#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

PROJECT_NAME="${FOODAI_PROJECT_NAME:-foodai}"
ENV_FILE="${FOODAI_ENV_FILE:-.env}"
PORT_OVERRIDE="${1:-}"

rand_hex() {
    if command -v openssl >/dev/null 2>&1; then
        openssl rand -hex "$1"
    else
        od -An -N"$1" -tx1 /dev/urandom | tr -d ' \n'
    fi
}

echo "=== FoodAI One-Command Docker Startup ==="

command -v docker >/dev/null 2>&1 || { echo "ERROR: Docker is not installed." >&2; exit 1; }
docker info >/dev/null 2>&1 || { echo "ERROR: Docker daemon is not running." >&2; exit 1; }
docker compose version >/dev/null 2>&1 || { echo "ERROR: Docker Compose v2 is required." >&2; exit 1; }

MODEL_PATH="ai-service/models/foodai-yolov8-seg-v1.pt"
EXPECTED_SHA="4FE690E1116E20E9F3B29F83209C9C775F16DBACEC1A9BF85733EA2FFA5ED46D"
if [ ! -f "$MODEL_PATH" ]; then
    echo "ERROR: Missing model weights at $MODEL_PATH" >&2
    exit 1
fi
FILE_BYTES="$(wc -c < "$MODEL_PATH" | tr -d ' ')"
if [ "$FILE_BYTES" -lt 1000000 ] && command -v git >/dev/null 2>&1; then
    echo "Pulling YOLOv8 model weights via Git LFS..."
    git lfs pull
fi
if command -v sha256sum >/dev/null 2>&1; then
    ACTUAL_SHA="$(sha256sum "$MODEL_PATH" | awk '{print toupper($1)}')"
else
    ACTUAL_SHA="$(shasum -a 256 "$MODEL_PATH" | awk '{print toupper($1)}')"
fi
if [ "$ACTUAL_SHA" != "$EXPECTED_SHA" ]; then
    echo "ERROR: Model SHA-256 mismatch (run 'git lfs pull'). Expected=$EXPECTED_SHA, Actual=$ACTUAL_SHA" >&2
    exit 1
fi
echo "[OK] Verified YOLOv8 Segmentation model SHA-256."

if [ ! -f "$ENV_FILE" ]; then
    cp .env.example "$ENV_FILE"
    chmod 600 "$ENV_FILE"
fi

if grep -q "CHANGE_ME_" "$ENV_FILE"; then
    DB_P="$(rand_hex 20)"
    ROOT_P="$(rand_hex 20)"
    JWT_S="$(rand_hex 36)"
    AI_K="$(rand_hex 24)"
    sed -i.bak \
        -e "s/CHANGE_ME_STRONG_DB_PASSWORD/$DB_P/g" \
        -e "s/CHANGE_ME_STRONG_ROOT_PASSWORD/$ROOT_P/g" \
        -e "s/CHANGE_ME_AT_LEAST_64_HEX_CHARACTERS_SECRET_KEY/$JWT_S/g" \
        -e "s/CHANGE_ME_INTERNAL_AI_SHARED_KEY/$AI_K/g" \
        "$ENV_FILE"
    rm -f "${ENV_FILE}.bak"
    chmod 600 "$ENV_FILE"
    echo "[OK] Generated cryptographic secrets in $ENV_FILE (mode 600)."
fi

if [ -n "$PORT_OVERRIDE" ]; then
    sed -i.bak \
        -e "s/^FOODAI_HTTP_PORT=.*/FOODAI_HTTP_PORT=${PORT_OVERRIDE}/" \
        -e "s|^FOODAI_CORS_ALLOWED_ORIGINS=.*|FOODAI_CORS_ALLOWED_ORIGINS=http://localhost:${PORT_OVERRIDE},http://localhost:3000|" \
        "$ENV_FILE"
    rm -f "${ENV_FILE}.bak"
fi

HTTP_PORT="$(grep -E '^FOODAI_HTTP_PORT=' "$ENV_FILE" | head -n1 | cut -d= -f2 | tr -d '\r' || true)"
HTTP_PORT="${HTTP_PORT:-8088}"

for img in "mysql:8.0" "python:3.11-slim" "maven:3.9.9-eclipse-temurin-21-alpine" "eclipse-temurin:21-jre-alpine" "nginx:1.27-alpine"; do
    if ! docker image inspect "$img" >/dev/null 2>&1; then
        echo "Pulling base image $img..."
        if ! docker pull "$img"; then
            echo "[WARN] Docker Hub pull failed for $img; falling back to mirror.gcr.io/library/$img..."
            docker pull "mirror.gcr.io/library/$img" && docker tag "mirror.gcr.io/library/$img" "$img"
        fi
    fi
done

echo "Building and starting FoodAI stack (project=$PROJECT_NAME, port=$HTTP_PORT)..."
if ! docker compose -p "$PROJECT_NAME" --env-file "$ENV_FILE" up -d --build; then
    echo "[WARN] Initial docker compose build encountered a transient error; retrying in 5s..."
    sleep 5
    docker compose -p "$PROJECT_NAME" --env-file "$ENV_FILE" up -d --build
fi

SERVICES=("mysql" "ai-service" "backend" "frontend")
DEADLINE=$(( $(date +%s) + 240 ))
while [ "$(date +%s)" -lt "$DEADLINE" ]; do
    ALL_OK=1
    for svc in "${SERVICES[@]}"; do
        CID="$(docker compose -p "$PROJECT_NAME" --env-file "$ENV_FILE" ps -q "$svc" 2>/dev/null | head -n1)"
        if [ -z "$CID" ]; then ALL_OK=0; break; fi
        ST="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$CID" 2>/dev/null || echo missing)"
        if [ "$ST" != "healthy" ]; then ALL_OK=0; break; fi
    done
    [ "$ALL_OK" -eq 1 ] && break
    sleep 4
done

for svc in "${SERVICES[@]}"; do
    CID="$(docker compose -p "$PROJECT_NAME" --env-file "$ENV_FILE" ps -q "$svc" 2>/dev/null | head -n1)"
    ST="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$CID" 2>/dev/null || echo missing)"
    if [ "$ST" != "healthy" ]; then
        echo "[ERROR] Service '$svc' failed healthcheck (status=$ST). Recent logs:" >&2
        docker compose -p "$PROJECT_NAME" --env-file "$ENV_FILE" logs --tail=40 "$svc" >&2
        exit 1
    fi
done

echo ""
echo "============================================================"
echo " FoodAI is running and healthy!"
echo " - Unified Web & API URL : http://localhost:${HTTP_PORT}"
echo " - Create Admin Account  : ./scripts/create-admin.sh"
echo " - Check Stack Status    : ./status.sh"
echo " - Backup Database       : ./scripts/backup-db.sh"
echo " - Stop Stack Safely     : ./stop.sh"
echo "============================================================"

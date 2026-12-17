#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

PROJECT_NAME="${FOODAI_PROJECT_NAME:-foodai}"
ENV_FILE="${FOODAI_ENV_FILE:-.env}"
TARGET_REF="${1:-}"

if [ -z "$TARGET_REF" ]; then
    echo "Usage: ./scripts/update-prod.sh <git-tag-or-branch>" >&2
    echo "Example: ./scripts/update-prod.sh v1.0.0" >&2
    exit 1
fi

if [ ! -f "$ENV_FILE" ]; then
    echo "ERROR: Missing $ENV_FILE. Run ./scripts/deploy-prod.sh first." >&2
    exit 1
fi

PREV_REF="$(git rev-parse --short HEAD)"
echo "=== FoodAI Safe Production Upgrade (current=$PREV_REF -> target=$TARGET_REF) ==="

# 1. Mandatory pre-upgrade MySQL backup
echo "[1/5] Creating pre-upgrade MySQL snapshot via scripts/backup-db.sh..."
FOODAI_PROJECT_NAME="$PROJECT_NAME" FOODAI_ENV_FILE="$ENV_FILE" ./scripts/backup-db.sh

# 2. Fetch signed/annotated tags and check out target release cleanly
echo "[2/5] Fetching target ref '$TARGET_REF' and Git LFS model weights..."
git fetch --tags --prune origin
git checkout "$TARGET_REF"
git lfs pull

# 3. Verify YOLOv8 weights checksum
MODEL_PATH="ai-service/models/foodai-yolov8-seg-v1.pt"
EXPECTED_SHA="$(grep -E 'FOODAI_EXPECTED_MODEL_SHA256:' compose.yaml | head -n1 | awk '{print $2}' | tr -d '\r"')"
EXPECTED_SHA="${EXPECTED_SHA:-4FE690E1116E20E9F3B29F83209C9C775F16DBACEC1A9BF85733EA2FFA5ED46D}"
if command -v sha256sum >/dev/null 2>&1; then
    ACTUAL_SHA="$(sha256sum "$MODEL_PATH" | awk '{print toupper($1)}')"
else
    ACTUAL_SHA="$(shasum -a 256 "$MODEL_PATH" | awk '{print toupper($1)}')"
fi
if [ "$ACTUAL_SHA" != "$EXPECTED_SHA" ]; then
    echo "ERROR: YOLOv8 model SHA-256 mismatch after checkout! Rolling back Git working tree to $PREV_REF..." >&2
    git checkout "$PREV_REF"
    exit 1
fi
echo "[3/5] Verified YOLOv8 model SHA-256 ($ACTUAL_SHA)."

# 4. Rebuild and roll out containers while preserving persistent volumes
echo "[4/5] Rebuilding and restarting containers (persistent volumes preserved)..."
docker compose -p "$PROJECT_NAME" -f compose.yaml -f compose.prod.yaml --env-file "$ENV_FILE" up -d --build --remove-orphans

# 5. Wait for all 5 services to pass healthchecks
echo "[5/5] Verifying service healthchecks..."
SERVICES=("mysql" "ai-service" "backend" "frontend" "caddy")
DEADLINE=$(( $(date +%s) + 270 ))
while [ "$(date +%s)" -lt "$DEADLINE" ]; do
    ALL_OK=1
    for svc in "${SERVICES[@]}"; do
        CID="$(docker compose -p "$PROJECT_NAME" -f compose.yaml -f compose.prod.yaml --env-file "$ENV_FILE" ps -q "$svc" 2>/dev/null | head -n1)"
        if [ -z "$CID" ]; then ALL_OK=0; break; fi
        ST="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$CID" 2>/dev/null || echo missing)"
        if [ "$ST" != "healthy" ]; then ALL_OK=0; break; fi
    done
    [ "$ALL_OK" -eq 1 ] && break
    sleep 4
done

for svc in "${SERVICES[@]}"; do
    CID="$(docker compose -p "$PROJECT_NAME" -f compose.yaml -f compose.prod.yaml --env-file "$ENV_FILE" ps -q "$svc" 2>/dev/null | head -n1)"
    ST="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$CID" 2>/dev/null || echo missing)"
    if [ "$ST" != "healthy" ]; then
        echo "[ERROR] Service '$svc' unhealthy after upgrade (status=$ST)!" >&2
        echo "Rollback command: git checkout $PREV_REF && git lfs pull && docker compose -p $PROJECT_NAME -f compose.yaml -f compose.prod.yaml --env-file $ENV_FILE up -d --build" >&2
        exit 1
    fi
done

echo "[OK] Upgrade to '$TARGET_REF' completed cleanly. Rollback ref if ever needed: $PREV_REF"

#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

PROJECT_NAME="${FOODAI_PROJECT_NAME:-foodai}"
ENV_FILE="${FOODAI_ENV_FILE:-.env}"
DOMAIN_ARG="${1:-}"

rand_hex() {
    if command -v openssl >/dev/null 2>&1; then
        openssl rand -hex "$1"
    else
        od -An -N"$1" -tx1 /dev/urandom | tr -d ' \n'
    fi
}

echo "=== FoodAI Hardened Production HTTPS Deployment ==="

command -v docker >/dev/null 2>&1 || { echo "ERROR: Docker is not installed." >&2; exit 1; }
docker info >/dev/null 2>&1 || { echo "ERROR: Docker daemon is not running." >&2; exit 1; }
docker compose version >/dev/null 2>&1 || { echo "ERROR: Docker Compose v2 is required." >&2; exit 1; }

# 1. Verify clean-catalog-only database seed (zero personal accounts, diaries, or logs)
if grep -InE 'INSERT INTO `?(users|user_profiles|user_goals|diary_meals|diary_items|audit_logs|recognition_sessions)`?' database/init/*.sql >/dev/null 2>&1; then
    echo "ERROR: Personal or operational records detected in database/init/*.sql! Aborting production deployment." >&2
    exit 1
fi
echo "[OK] Verified clean catalog-only database initialization scripts."

# 2. Verify YOLOv8 Segmentation weights via Git LFS & SHA-256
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

# 3. Bootstrap .env safely (mode 600, never echoing secrets)
if [ ! -f "$ENV_FILE" ]; then
    cp .env.example "$ENV_FILE"
    chmod 600 "$ENV_FILE"
fi
chmod 600 "$ENV_FILE"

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

if [ -n "$DOMAIN_ARG" ]; then
    if grep -qE '^FOODAI_PUBLIC_DOMAIN=' "$ENV_FILE"; then
        sed -i.bak -e "s|^FOODAI_PUBLIC_DOMAIN=.*|FOODAI_PUBLIC_DOMAIN=${DOMAIN_ARG}|" "$ENV_FILE"
    else
        printf '\nFOODAI_PUBLIC_DOMAIN=%s\n' "$DOMAIN_ARG" >> "$ENV_FILE"
    fi
    sed -i.bak -e "s|^FOODAI_CORS_ALLOWED_ORIGINS=.*|FOODAI_CORS_ALLOWED_ORIGINS=https://${DOMAIN_ARG}|" "$ENV_FILE"
    rm -f "${ENV_FILE}.bak"
fi

PUBLIC_DOMAIN="$(grep -E '^FOODAI_PUBLIC_DOMAIN=' "$ENV_FILE" | head -n1 | cut -d= -f2 | tr -d '\r ' || true)"
if [ -z "$PUBLIC_DOMAIN" ] || [ "$PUBLIC_DOMAIN" = "localhost" ] || [ "$PUBLIC_DOMAIN" = "foodai.yourdomain.com" ]; then
    echo "ERROR: Set a valid public domain in $ENV_FILE (FOODAI_PUBLIC_DOMAIN=<your-domain>) or pass it as: ./scripts/deploy-prod.sh <your-domain>" >&2
    echo "Tip: Free DNS options include <subdomain>.duckdns.org or <PUBLIC_IPV4>.sslip.io pointing to this VM's public IPv4." >&2
    exit 1
fi
echo "[OK] Target HTTPS domain: https://${PUBLIC_DOMAIN}"

# 4. Validate merged Docker Compose production configuration & pre-pull official images (with mirror.gcr.io fallback)
docker compose -p "$PROJECT_NAME" -f compose.yaml -f compose.prod.yaml --env-file "$ENV_FILE" config -q

for img in "mysql:8.0" "python:3.11-slim" "maven:3.9.9-eclipse-temurin-21-alpine" "eclipse-temurin:21-jre-alpine" "nginx:1.27-alpine" "caddy:2.8-alpine"; do
    if ! docker image inspect "$img" >/dev/null 2>&1; then
        echo "Pulling base image $img..."
        if ! docker pull "$img"; then
            echo "[WARN] Docker Hub pull failed for $img; falling back to mirror.gcr.io/library/$img..."
            docker pull "mirror.gcr.io/library/$img" && docker tag "mirror.gcr.io/library/$img" "$img"
        fi
    fi
done

# 5. Build and launch all 5 services (mysql, ai-service, backend, frontend, caddy)
echo "Building and launching hardened production stack (project=$PROJECT_NAME)..."
docker compose -p "$PROJECT_NAME" -f compose.yaml -f compose.prod.yaml --env-file "$ENV_FILE" up -d --build --remove-orphans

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
        echo "[ERROR] Service '$svc' failed healthcheck (status=$ST). Recent logs:" >&2
        docker compose -p "$PROJECT_NAME" -f compose.yaml -f compose.prod.yaml --env-file "$ENV_FILE" logs --tail=40 "$svc" >&2
        exit 1
    fi
done

echo ""
echo "============================================================"
echo " FoodAI Production HTTPS Stack is LIVE and HEALTHY!"
echo " - Public HTTPS URL     : https://${PUBLIC_DOMAIN}"
echo " - Exposed Host Ports   : 80/tcp, 443/tcp, 443/udp ONLY"
echo " - Isolated Internal    : mysql:3306, ai-service:8000, backend:8080, frontend:80"
echo " - Create First Admin   : ./scripts/create-admin.sh \"admin@${PUBLIC_DOMAIN}\" \"FoodAI Administrator\""
echo " - Backup Database      : ./scripts/backup-db.sh"
echo " - Upgrade Version      : ./scripts/update-prod.sh <release-tag>"
echo "============================================================"

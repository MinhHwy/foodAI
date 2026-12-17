#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
PROJECT_NAME="${FOODAI_PROJECT_NAME:-foodai}"
ENV_FILE="${FOODAI_ENV_FILE:-.env}"
HTTP_PORT=8088
if [ -f "$ENV_FILE" ]; then
    P="$(grep -E '^FOODAI_HTTP_PORT=' "$ENV_FILE" | head -n1 | cut -d= -f2 | tr -d '\r' || true)"
    HTTP_PORT="${P:-8088}"
    docker compose -p "$PROJECT_NAME" --env-file "$ENV_FILE" ps
else
    docker compose -p "$PROJECT_NAME" ps
fi
curl -fsS "http://localhost:${HTTP_PORT}/api/health" && echo "" || echo "[WARN] Backend health endpoint unreachable on port ${HTTP_PORT}"

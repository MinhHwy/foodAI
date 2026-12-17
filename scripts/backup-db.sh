#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

PROJECT_NAME="${FOODAI_PROJECT_NAME:-foodai}"
ENV_FILE="${FOODAI_ENV_FILE:-.env}"
OUT_DIR="${1:-backups}"
mkdir -p "$OUT_DIR"

STAMP="$(date +%Y%m%d_%H%M%S)"
OUT_FILE="${OUT_DIR}/foodai_backup_${STAMP}.sql"

docker compose -p "$PROJECT_NAME" --env-file "$ENV_FILE" exec -T mysql \
    sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump --no-defaults -u root --single-transaction --routines --triggers --default-character-set=utf8mb4 "$MYSQL_DATABASE"' > "$OUT_FILE"

echo "[OK] Backup saved to $OUT_FILE"

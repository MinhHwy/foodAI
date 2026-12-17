#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

PROJECT_NAME="${FOODAI_PROJECT_NAME:-foodai}"
ENV_FILE="${FOODAI_ENV_FILE:-.env}"
ADMIN_EMAIL="${1:-admin@foodai.local}"
ADMIN_NAME="${2:-FoodAI Administrator}"

if [ ! -f "$ENV_FILE" ]; then
    echo "ERROR: $ENV_FILE not found. Run ./start.sh first." >&2
    exit 1
fi

NORM_EMAIL="$(printf '%s' "$ADMIN_EMAIL" | tr '[:upper:]' '[:lower:]' | xargs)"
SQL_EMAIL="${NORM_EMAIL//\'/\'\'}"
HTTP_PORT="$(grep -E '^FOODAI_HTTP_PORT=' "$ENV_FILE" | head -n1 | cut -d= -f2 | tr -d '\r' || true)"
HTTP_PORT="${HTTP_PORT:-8088}"

EXISTING="$(printf "SELECT CONCAT(id, ':', role) FROM users WHERE LOWER(email) = '%s' LIMIT 1;\n" "$SQL_EMAIL" \
    | docker compose -p "$PROJECT_NAME" --env-file "$ENV_FILE" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --no-defaults -u root -D "$MYSQL_DATABASE" -N -s' | tr -d '\r')"

if [[ "$EXISTING" =~ ^[0-9]+:ADMIN$ ]]; then
    echo "[OK] Account '$NORM_EMAIL' is already ADMIN (idempotent, no changes made)."
    exit 0
fi

if [ -z "$EXISTING" ]; then
    read -r -s -p "Enter password for new Admin account ($NORM_EMAIL, min 8 chars): " ADMIN_PWD
    echo ""
    if [ "${#ADMIN_PWD}" -lt 8 ]; then
        echo "ERROR: Admin password must be at least 8 characters." >&2
        exit 1
    fi
    JSON_PAYLOAD="$(python3 -c 'import json, sys; print(json.dumps({"fullName": sys.argv[1], "email": sys.argv[2], "password": sys.argv[3]}))' "$ADMIN_NAME" "$NORM_EMAIL" "$ADMIN_PWD")"
    unset ADMIN_PWD
    curl -fsS -X POST "http://localhost:${HTTP_PORT}/api/v1/auth/register" \
        -H "Content-Type: application/json" \
        -d "$JSON_PAYLOAD" >/dev/null
    unset JSON_PAYLOAD
    echo "[OK] Registered '$NORM_EMAIL' via Backend BCrypt pipeline."
fi

cat <<EOF | docker compose -p "$PROJECT_NAME" --env-file "$ENV_FILE" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --no-defaults -u root -D "$MYSQL_DATABASE"'
SET NAMES utf8mb4;
START TRANSACTION;
SET @uid := (SELECT id FROM users WHERE LOWER(email) = '${SQL_EMAIL}' FOR UPDATE);
SELECT IF(@uid IS NOT NULL, 'admin_user_found ok', (SELECT 1 UNION ALL SELECT 2)) AS user_guard;
UPDATE users SET role = 'ADMIN', account_status = 'ACTIVE', token_version = COALESCE(token_version, 0) + 1 WHERE id = @uid;
INSERT INTO audit_logs (actor_user_id, actor_email, action_code, object_type, object_id, outcome, details_json, created_at)
VALUES (@uid, '${SQL_EMAIL}', 'ADMIN_BOOTSTRAP_PROMOTE', 'USER', @uid, 'SUCCESS', JSON_OBJECT('source', 'scripts/create-admin.sh', 'role', 'ADMIN'), UTC_TIMESTAMP(3));
COMMIT;
EOF

echo "[OK] Account '$NORM_EMAIL' promoted to ADMIN. Sign in at http://localhost:${HTTP_PORT}"

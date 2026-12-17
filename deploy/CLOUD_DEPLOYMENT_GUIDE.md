# FoodAI — Production Cloud Deployment & Operations Runbook

This runbook documents how to deploy the exact **5-container FoodAI Docker Compose production architecture** (`caddy` + `frontend` + `backend` + `ai-service` + `mysql`) onto a Linux Cloud VM (`Ubuntu 24.04 LTS`, `x86_64` or `arm64`) with **automatic Let's Encrypt HTTPS**, **strict firewall isolation**, **clean catalog-only database initialization**, **resource caps**, **backup/restore**, and **safe version upgrades**.

---

## 1. Production Network & Security Boundary

```mermaid
flowchart LR
    Internet["Public Internet\nUsers & Admins"] -->|"TCP 80 (HTTP->HTTPS)\nTCP/UDP 443 (TLS 1.3)"| Firewall["Cloud NSG / Security List\n+ Host UFW Firewall"]
    Firewall -->|"80 / 443 ONLY"| Caddy["Caddy 2.8 Reverse Proxy\nAuto Let's Encrypt TLS + HSTS"]
    subgraph PrivateBridge["Private Docker Network (foodai_internal — NO Host Ports)"]
        Caddy -->|"http://frontend:80"| Frontend["Nginx 1.27 SPA\nStatic UI + /api Proxy"]
        Frontend -->|"http://backend:8080"| Backend["Spring Boot 4.1.2 (Java 21)\nNon-root user: foodai"]
        Backend -->|"jdbc:mysql://mysql:3306"| MySQL[("MySQL 8.0\n27 Tables + Clean Catalog")]
        Backend -->|"http://ai-service:8000"| AI["FastAPI + YOLOv8-seg CPU\nNon-root user: foodai"]
    end
```

- **Exposed Public Ports:**
  - `80/tcp` (HTTP ACME challenge & redirect to HTTPS)
  - `443/tcp` and `443/udp` (HTTPS TLS 1.2/1.3 & HTTP/3 via Caddy)
  - `22/tcp` (SSH administration — restrict to owner IP CIDR in Cloud Security List / NSG; key-only SSH, password auth disabled)
- **Strictly Non-Exposed Internal Services:**
  - `compose.prod.yaml` strips `frontend`'s local `:8088` port (`ports: !reset []`).
  - `mysql:3306`, `ai-service:8000`, `backend:8080`, and `frontend:80` bind **zero** host ports and cannot be reached directly from the Internet.
- **Clean Data Policy:**
  - Production cloud deployments initialize exclusively from `database/init/01_schema.sql` and `database/init/02_seed_catalog.sql` (`27` tables, `0` users, `20` base foods, `178` variants, `444` portions).
  - `scripts/deploy-prod.sh` aborts immediately if any personal rows (`users`, `user_profiles`, `user_goals`, `diary_meals`, `diary_items`, `audit_logs`, `recognition_sessions`) appear in `database/init/*.sql`. Never copy local `.env`, database backups, or `uploads` volumes from development machines to public cloud servers.

---

## 2. Host Preparation (Ubuntu 24.04 LTS — `x86_64` or `arm64`)

### 2.1 Configure 2 GB Swap File (Recommended Protection During Maven/Docker Builds)
```bash
sudo fallocate -l 2G /swapfile
sudo chmod 600 /swapfile
sudo mkswap /swapfile
sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
```

### 2.2 Install Docker Engine, Docker Compose v2, Git & Git LFS
```bash
sudo apt-get update
sudo apt-get install -y ca-certificates curl git git-lfs ufw
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker "$USER"
git lfs install
# Log out and reconnect SSH so group membership applies
```

### 2.3 Configure Cloud Firewall & Host `ufw`
1. In your cloud provider's **Security List / Network Security Group (NSG)**, allow inbound:
   - `TCP 22` from `<YOUR_ADMIN_IP>/32`
   - `TCP 80` from `0.0.0.0/0`
   - `TCP 443` and `UDP 443` from `0.0.0.0/0`
   - Deny all other inbound ports (`3306`, `8000`, `8080`, `8088` must remain closed).
2. Enable host `ufw` on the VM:
   ```bash
   sudo ufw default deny incoming
   sudo ufw default allow outgoing
   sudo ufw allow 22/tcp
   sudo ufw allow 80/tcp
   sudo ufw allow 443/tcp
   sudo ufw allow 443/udp
   sudo ufw --force enable
   sudo ufw status verbose
   ```
   *(Note: Because `compose.prod.yaml` publishes **only** `80` and `443` on `caddy` and resets `frontend` ports to `[]`, Docker's `iptables` NAT rules will never expose `3306`, `8000`, `8080`, or `8088` on host interfaces.)*

---

## 3. Domain & Zero-Cost Automatic HTTPS Options

Caddy automatically obtains and renews trusted **Let's Encrypt** TLS certificates (required by modern browsers for Camera WebRTC and Geolocation APIs). Choose one of:

1. **Free Subdomain (Recommended \$0 Option — DuckDNS):**
   - Reserve `<your-app>.duckdns.org` at https://www.duckdns.org and point it to your VM's public IPv4 address.
2. **Zero-Registration IP-Based Domain (`sslip.io` — Instant \$0 Testing):**
   - Use `<DASHED-PUBLIC-IP>.sslip.io` (for example, `203-0-113-42.sslip.io`), which resolves directly to `203.0.113.42` and supports real Let's Encrypt HTTPS certificates.
3. **Custom Domain:**
   - Create an `A` record (e.g., `foodai.yourdomain.com`) pointing to your VM's public IPv4 address (if using Cloudflare DNS, set proxy mode to **DNS Only / Grey Cloud** during initial Let's Encrypt HTTP-01 issuance, or **Full (Strict)** SSL).

---

## 4. One-Command Production Deployment & Secret Management

Clone the verified `v1.0.0` release tag and launch via `scripts/deploy-prod.sh`:

```bash
git clone --branch v1.0.0 https://github.com/MinhHwy/foodAI.git
cd foodAI
git lfs pull
chmod +x start.sh stop.sh status.sh scripts/*.sh

./scripts/deploy-prod.sh foodai.example.duckdns.org
```

### Secret Management Rules
- `scripts/deploy-prod.sh` creates `.env` with `chmod 600` (owner read/write only) and populates cryptographically random values (`openssl rand -hex`) for:
  - `DB_PASSWORD` (40 hex chars)
  - `DB_ROOT_PASSWORD` (40 hex chars)
  - `FOODAI_JWT_SECRET` (72 hex chars / 288-bit entropy)
  - `FOODAI_AI_API_KEY` (48 hex chars)
- Optional external keys (`CLOUDINARY_*`, `GEOAPIFY_API_KEY`, `GEMINI_API_KEY`) can be edited in `.env` (`nano .env`) followed by `./scripts/deploy-prod.sh`.
- **Bootstrap the Dedicated Admin Account** (interactive BCrypt hashing, zero default admin password):
  ```bash
  ./scripts/create-admin.sh "admin@foodai.example.duckdns.org" "FoodAI Administrator"
  ```

---

## 5. Resource Limits, Healthchecks & Persistent Volumes

### Container Ceilings (`compose.prod.yaml`)
| Service | CPU Limit | Memory Limit | Measured Steady RAM | Restart Policy | Healthcheck |
|---|---:|---:|---:|---|---|
| `mysql` (`8.0`) | `0.75` | `900M` | `~470 MiB` | `unless-stopped` | TCP SQL query (`food_portions == 444`) |
| `ai-service` (`YOLOv8-seg`) | `1.00` | `1400M` | `~325 MiB` (`~950 MiB` peak inference) | `unless-stopped` | `GET /health` (`model_loaded && class_count == 20`) |
| `backend` (`Spring Boot 4.1`) | `0.75` | `900M` (`MaxRAMPercentage=70%`) | `~600 MiB` | `unless-stopped` | `GET /api/health` (`200 OK`) |
| `frontend` (`Nginx 1.27`) | `0.25` | `128M` | `~14 MiB` | `unless-stopped` | `GET http://127.0.0.1:80/` |
| `caddy` (`2.8-alpine`) | `0.25` | `128M` | `~28 MiB` | `unless-stopped` | `GET http://127.0.0.1:2019/config/` |
| **Total Ceiling** | **`3.00`** | **`3456M (~3.38 GiB)`** | **`~1.44 GiB` steady** | All `unless-stopped` | JSON logs capped at `3 x 10MB`/service |

### Persistent Named Volumes
- `foodai_foodai_mysql_data`: MySQL 8 InnoDB datafiles (`/var/lib/mysql`)
- `foodai_foodai_uploads_data`: User food recognition uploads (`/app/data/uploads`)
- `foodai_foodai_caddy_data` & `foodai_foodai_caddy_config`: Let's Encrypt TLS certificates & ACME account keys (`/data`, `/config`)

---

## 6. Backup, Automated Retention & Disaster Restore

### Manual & Scheduled Daily Backup (`cron`)
```bash
# Run on-demand backup (writes timestamped .sql + SHA-256 to ./backups/, mode 600):
./scripts/backup-db.sh

# Optional daily 02:30 Asia/Ho_Chi_Minh cron job keeping 14 days of backups:
(crontab -l 2>/dev/null; echo '30 2 * * * cd '"$PWD"' && ./scripts/backup-db.sh && find backups/ -name "foodai_backup_*.sql" -mtime +14 -delete') | crontab -
```

### Full Database & Uploads Restore
```bash
# Restore MySQL snapshot transactionally:
cat backups/foodai_backup_YYYYMMDD_HHMMSS.sql | docker compose -p foodai -f compose.yaml -f compose.prod.yaml --env-file .env exec -T mysql \
  sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --no-defaults -u root -D "$MYSQL_DATABASE"'

# Archive uploaded food images volume:
docker run --rm -v foodai_foodai_uploads_data:/uploads:ro -v "$PWD/backups":/backup alpine \
  tar -czf "/backup/uploads_$(date +%Y%m%d_%H%M%S).tar.gz" -C /uploads .
```

---

## 7. Safe Version Upgrade & Instant Rollback

Use `scripts/update-prod.sh` to upgrade between verified release tags (`v1.0.0` -> `v1.x.y`):

```bash
./scripts/update-prod.sh v1.0.0
```

`update-prod.sh` automatically:
1. Snapshots MySQL via `./scripts/backup-db.sh` before changing anything.
2. Fetches tags, checks out the target tag, and runs `git lfs pull`.
3. Verifies the YOLOv8 SHA-256 checksum before rebuilding containers.
4. Rebuilds and restarts services with `--remove-orphans` without touching persistent volumes.
5. Verifies all 5 container healthchecks and prints the exact one-line rollback command if any healthcheck fails.

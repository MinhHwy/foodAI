# FoodAI — Intelligent Vietnamese Food Recognition & Personalized Nutrition Platform

FoodAI is a full-stack **Human-in-the-Loop (HITL)** Vietnamese food recognition, nutrition tracking, home-cooking cost estimation, personalized Eat Out recommendation, and interactive location search system with an isolated **User Workspace** and **Dedicated Admin Workspace**.

---

## 1. System Architecture & Human-in-the-Loop Principles

FoodAI enforces strict scientific honesty for single-image dietary assessment:
1. **AI Base-Food Detection Only:** A trained 20-class **YOLOv8 Instance Segmentation** model (`foodai-yolov8-v1`) detects individual base food instances and normalized bounding boxes (`banh_mi`, `pho_bo`, `com_tam`, `bun_bo`, etc.). AI never fabricates hidden ingredients, gram weights, or authoritative calories from pixels alone.
2. **Human-in-the-Loop Confirmation:** Users review, add, remove, or correct base foods, choose specific culinary **variants** (`178` variants across `20` base foods), and select **portions** (`444` portion definitions: `SMALL` / `MEDIUM` / `LARGE`) or enter exact consumed weight (`0.01 g – 5,000 g`).
3. **Backend-Authoritative Nutrition:** Spring Boot calculates energy and macronutrients (`kcal`, `protein`, `carbs`, `fat`) exclusively from traceable catalog references (**Vietnamese National Institute of Nutrition [NIN]**, **USDA FoodData Central**, and transparent **recipe calculations**). Variants without verified composition remain `PENDING` (`null` — never silently converted to `0`).
4. **Unified-Origin Containerized Deployment:** Nginx serves the SPA and reverse-proxies `/api/*` to Spring Boot over a private Docker network. MySQL 8 and the FastAPI YOLOv8 AI Service remain isolated from public network exposure.

```mermaid
flowchart LR
    Browser["User / Admin Browser"] -->|"HTTP :8088 or HTTPS :443"| Nginx["Nginx Unified Entrypoint\n(Static SPA + /api Reverse Proxy)"]
    subgraph DockerInternal["Private Docker Network (foodai_internal)"]
        Nginx -->|"/api/*"| Backend["Spring Boot 4.1.2 (Java 21)\nHITL Nutrition, Eat Out, RBAC Admin"]
        Backend -->|"JDBC :3306"| MySQL[("MySQL 8.0\n27 Tables + Sanitized Catalog")]
        Backend -->|"REST / Multipart :8000"| AI["FastAPI + YOLOv8-seg (CPU)\n20 Base Vietnamese Foods"]
        Backend --- Uploads[("Persistent Volume\nfoodai_uploads_data")]
        MySQL --- DBData[("Persistent Volume\nfoodai_mysql_data")]
    end
    Backend -.->|"Live POI & Area Geocoding"| OSM["OpenStreetMap Live\n(Photon + Nominatim) / Optional Geoapify"]
    Browser -.->|"Interactive Map Tiles"| Tiles["Leaflet + OpenStreetMap Tiles"]
```

---

## 2. Core Capabilities

- **Multi-Food AI Scanning & HITL Meal Review:** Upload or capture meal photos, review multiple detected dishes independently, pick variants and portions, preview sourced nutrition, and save immutable nutrition snapshots to the Food Diary.
- **Health Profile & Mifflin–St Jeor Targets:** Authoritative BMR, TDEE, daily calorie, and macro (`Protein` / `Carbs` / `Fat`) calculation supporting `LOSE`, `MAINTAIN`, and `GAIN` goals, allergies, and dietary preferences.
- **Personalized Eat Out Recommendations:** Suggests real Vietnamese dish variants and portion sizes tailored to remaining daily calories/macros, meal type, budget, allergies, and preferences—including supportive lighter balanced choices when daily calories are exceeded and honest handling of `PARTIAL`/`UNKNOWN` diary entries.
- **Integrated Real Location Search & Interactive Map:** Search restaurants, cafes, markets, supermarkets, or Vietnamese food keywords (`phở bò`, `bánh mì`, `cà phê`, `cơm gà`) by temporary 5-minute browser geolocation (with explicit consent) or **manual area entry** (`Hải Châu, Đà Nẵng`, `Quận 1, TP.HCM`) directly inside FoodAI on a synchronized Leaflet map + place list. Google Maps opens **only** when the user explicitly clicks `"Chỉ đường ↗"` (without leaking user origin coordinates).
- **Cook at Home (`30` Household Recipes & `76` Reference Prices):** Dynamic serving scaling (`1–20` people), pantry deduction, preparation checklist persistence, and consumption vs. remaining shopping cost breakdown.
- **Dedicated Admin Workspace:** Strictly isolated 11-module management console (`Dashboard`, `Users`, `Foods`, `Variants`, `Portions`, `Recipes`, `Prices`, `Recognition Feedback`, `Locations`, `Audit Logs`, `System Health`) protected by JWT RBAC (`ROLE_ADMIN`), `Idempotency-Key`, optimistic `ETag` (`If-Match`), `READ_COMMITTED` row locking, and last-admin protection.

---

## 3. Prerequisites (Clean Machine Installation)

You do **not** need local Java, Maven, Python, PyTorch, Node.js, or MySQL installed on the host machine.

Required tools:
- **Git** + **Git LFS** (`git lfs install` — required to pull the `22.77 MB` YOLOv8 segmentation weights `foodai-yolov8-seg-v1.pt`)
- **Docker Desktop** (Windows / macOS) or **Docker Engine + Docker Compose v2** (Linux), with at least `4 GB` RAM allocated to Docker.

---

## 4. One-Command Quick Start

### Windows (PowerShell 5.1+)
```powershell
git clone https://github.com/MinhHwy/foodAI.git
cd foodAI
git lfs pull

.\start.ps1
```

### Linux / macOS
```bash
git clone https://github.com/MinhHwy/foodAI.git
cd foodAI
git lfs pull

chmod +x start.sh stop.sh status.sh scripts/*.sh
./start.sh
```

### What `start.ps1` / `start.sh` Does Automatically
1. Verifies Docker & Docker Compose v2 readiness.
2. Verifies YOLOv8 segmentation weights (`ai-service/models/foodai-yolov8-seg-v1.pt`) against SHA-256 `4FE690E1116E20E9F3B29F83209C9C775F16DBACEC1A9BF85733EA2FFA5ED46D`.
3. Generates `.env` from `.env.example` on first run with cryptographically strong random secrets (`DB_PASSWORD`, `DB_ROOT_PASSWORD`, `FOODAI_JWT_SECRET`, `FOODAI_AI_API_KEY`).
4. Initializes a **clean 27-table MySQL 8 database** seeded with `20` base foods, `20` YOLOv8 mappings, `178` variants (`11 VERIFIED`, `137 ESTIMATED`, `30 PENDING`), and `444` portions (**zero** personal users, diaries, or audit logs).
5. Waits for all 4 service healthchecks (`mysql`, `ai-service`, `backend`, `frontend`) and opens the unified application at:
   - **http://localhost:8088** (customizable via `-Port <port>` or `FOODAI_HTTP_PORT` in `.env`).

---

## 5. First-Run Dedicated Admin Account Setup

FoodAI ships with **zero** hardcoded default Admin passwords. After starting the stack, create or promote your dedicated Admin account interactively:

- **Windows:**
  ```powershell
  .\scripts\create-admin.ps1 -Email "admin@foodai.local" -FullName "FoodAI Administrator"
  ```
- **Linux / macOS:**
  ```bash
  ./scripts/create-admin.sh "admin@foodai.local" "FoodAI Administrator"
  ```

The script is idempotent, hashes passwords through the Backend's BCrypt pipeline, promotes the user transactionally to `ADMIN`, writes an `ADMIN_BOOTSTRAP_PROMOTE` entry to `audit_logs`, and never echoes or logs your password.

---

## 6. Feature Portability Matrix (Zero-Key vs. Optional External Keys)

Every core FoodAI workflow works immediately on a fresh clone **without** private third-party API keys:

| Capability | Zero-Key Default Mode (Out-of-the-Box) | Optional External Upgrade (`.env`) |
|---|---|---|
| **Food Image Upload & AI Scan** | Persistent local storage volume (`foodai_uploads_data`) + direct multipart streaming to YOLOv8 container | Set `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` for cloud CDN hosting |
| **YOLOv8 Food Segmentation** | Local CPU container (`foodai-yolov8-seg-v1.pt`, 20 classes) | None required (100% self-contained) |
| **HITL Nutrition, Diary, Health Goals, Eat Out & Cook-Home** | Local MySQL 8 (`27` tables, `178` variants, `444` portions, `30` recipes, `76` prices) | None required (100% self-contained) |
| **In-App Place Search, Area Geocoding & Interactive Map** | OpenStreetMap Live (`Photon` POI search + `Nominatim` geocoding) + Leaflet OSM tiles + Đà Nẵng store catalog | Set `GEOAPIFY_API_KEY` to enable commercial Geoapify Places alongside OpenStreetMap |
| **FoodAI Nutrition Assistant** | Deterministic server-side nutrition, goal & diary advisor | Set `GEMINI_API_KEY` to enable generative Gemini conversational replies |

---

## 7. Operations: Status, Stop, Backup & Restore

| Task | Windows PowerShell | Linux / macOS |
|---|---|---|
| **Check service health** | `.\status.ps1` | `./status.sh` |
| **Stop services (keep data)** | `.\stop.ps1` | `./stop.sh` |
| **Backup MySQL database** | `.\scripts\backup-db.ps1` | `./scripts/backup-db.sh` |

### Restoring a Database Backup
```bash
cat backups/foodai_backup_YYYYMMDD_HHMMSS.sql | docker compose --env-file .env exec -T mysql \
  sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --no-defaults -u root -D "$MYSQL_DATABASE"'
```

> **Data Safety Note:** `stop.ps1` / `stop.sh` never removes Docker volumes. Avoid running `docker compose down -v` unless you intentionally want to wipe all database records and uploaded images.

---

## 8. Production Cloud Deployment (Automatic HTTPS)

For public Linux VMs (`>= 2 vCPU`, `>= 4 GB RAM` recommended — e.g., Oracle Cloud Always Free Ampere A1 VM):
1. Point your DNS `A` record (or free `<subdomain>.duckdns.org` / `<DASHED-IP>.sslip.io`) to the VM's public IPv4 and allow only TCP `80`, TCP/UDP `443`, and restricted SSH `22` through the firewall.
2. Launch the hardened 5-container HTTPS stack (`caddy` + `frontend` + `backend` + `ai-service` + `mysql`) with one command:
   ```bash
   chmod +x start.sh stop.sh status.sh scripts/*.sh
   ./scripts/deploy-prod.sh foodai.yourdomain.com
   ```
3. For zero-data-loss version upgrades between release tags (with automatic pre-upgrade MySQL backup and YOLOv8 checksum verification):
   ```bash
   ./scripts/update-prod.sh v1.0.0
   ```
Caddy automatically provisions and renews Let's Encrypt HTTPS certificates (`ports: !reset []` keeps `mysql:3306`, `ai-service:8000`, `backend:8080`, and `frontend:80` strictly isolated inside the private bridge network). See [deploy/CLOUD_DEPLOYMENT_GUIDE.md](deploy/CLOUD_DEPLOYMENT_GUIDE.md) for the complete firewall, resource limit, backup/restore, and rollback runbook.

---

## 9. Running Automated Test Suites Locally

- **Backend (Java 21 + Maven):** `cd backend && ./mvnw test`
- **Frontend (Node 20+):** `cd frontend && npm test && npm run test:hitl`
- **AI Service (Python 3.11+):** `cd ai-service && python -m unittest discover -s tests -v`
- **Catalog Invariants:** `python -m unittest database/tests/test_variant_catalog.py -v`

---

## 10. Scientific & Data Provenance Disclaimers

- Nutrition estimates derive from documented **NIN**, **USDA FoodData Central**, and transparent recipe calculations per `100 g` edible portion; actual restaurant preparation, oil usage, and portion weights vary.
- Eat Out prices (`DN_PILOT` — Đà Nẵng reference range) and Cook-at-Home ingredient costs are reference estimates, not binding vendor quotes.
- Map results from OpenStreetMap / Geoapify indicate geographic proximity (straight-line Haversine distance) and category/keyword relevance; FoodAI does not claim verified restaurant menus, operating hours, or allergen-free kitchens.
- **OpenStreetMap Fair-Use & Production Capacity Notice:** Out-of-the-box zero-key location search uses public OpenStreetMap services (`nominatim.openstreetmap.org` for manual-area geocoding, `photon.komoot.io` for OSM POI search, and OpenStreetMap raster tiles via Leaflet) with visible `© OpenStreetMap contributors (ODbL)` attribution, identifying `User-Agent` (`FOODAI_OSM_USER_AGENT`), explicit submit-only queries (no keystroke autocomplete), global `>= 1.1s` Nominatim request pacing, and short-TTL in-memory caching. Public OSM endpoints do **not** provide unlimited commercial throughput; high-traffic production deployments must configure `GEOAPIFY_API_KEY` (and commercial/self-hosted map tiles) or point `FOODAI_OSM_PHOTON_URL` and `FOODAI_OSM_NOMINATIM_URL` to self-hosted instances.

---

## 11. License, Third-Party Notices & Network Source Disclosure

- **Repository License:** FoodAI integrates Ultralytics YOLOv8 and distributes YOLOv8 segmentation checkpoint weights (`ai-service/models/foodai-yolov8-seg-v1.pt`), and is distributed under the **GNU Affero General Public License v3.0 (GNU AGPL-3.0)** — see [LICENSE](LICENSE).
- **AGPL-3.0 §13 Corresponding Source:** Any public or network-accessible deployment must keep Corresponding Source available to network users (`https://github.com/MinhHwy/foodAI/tree/v1.0.0`). Proprietary closed-source deployment without source disclosure requires replacing the AGPL-3.0 Ultralytics runtime/checkpoint or obtaining an Enterprise License from Ultralytics Inc.
- **Third-Party Software, Fonts & Data Attributions:** See [NOTICE](NOTICE) and `database/data/data03/ATTRIBUTION.md` for complete attributions covering Leaflet (`BSD-2-Clause`), Lucide (`ISC`), Inter & Plus Jakarta Sans (`SIL OFL-1.1`), Apache Maven Wrapper (`Apache-2.0`), *Sa Pa Cookbook* recipe adaptation (`CC BY 4.0`), OpenStreetMap (`ODbL 1.0`), USDA FoodData Central (`CC0 1.0`), and NIN Vietnam reference citations.


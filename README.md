# FoodAI MVP checkpoint

FoodAI Scanner V3.1 nhận diện từng món trong ảnh chụp hoặc tranh 2D. Trang web gọi Spring và dịch vụ AI qua luồng Cloudinary hiện có. Chỉ ghi nhật ký sau khi người dùng xác nhận.

## Quick start (one-click)

Prerequisites: JDK 21, MySQL 8 running on port 3306, Python with the AI service venv.

Nhấp đúp [START_FOODAI.bat](START_FOODAI.bat) để mở [FoodAI tại 127.0.0.1:5500](http://127.0.0.1:5500/). Launcher bật Scanner V3.1, tự chọn cổng Spring và cấu hình giao diện. Chạy lại khi dịch vụ đang hoạt động sẽ mở lại cùng ứng dụng. [Cách chuẩn bị mô hình trên máy mới](foodai-ai-service/README.md).

| Script | What it does |
|---|---|
| `START_FOODAI.bat` | Kiểm tra MySQL, khởi động AI V3.1 ở 8000, Spring ở 8080 hoặc 8081 khi 8080 bận, giao diện ở 5500 rồi mở trình duyệt |
| `STOP_FOODAI.bat` | Stops only FoodAI-managed processes; does not kill MySQL or unrelated apps |
| `STATUS_FOODAI.bat` | Shows port, PID, and health status of each service |

The launcher auto-detects the project root, reuses the existing Python venv, and writes logs to `tools/launcher/logs/`. It will not start duplicate processes or kill ports owned by other applications.

## Start manually

Requires JDK 21, MySQL 8, and the matching separate AI service. Existing local credentials/JWT are preserved; no password re-entry is needed:

```powershell
Set-Location .\backend
.\config\Start-Local.ps1
```

The backend launcher uses only `127.0.0.1:3306/foodai_staging`, verifies resolved configuration and the actual DataSource with SELECT, keeps `ddl-auto=validate`, and never initializes/migrates the database. It reads ignored `config/credentials.local.properties` and `config/application.properties`; these must never be committed. See [backend setup](backend/README.md) for a new checkout.

Start the integrated FastAPI AI service using [AI service setup](foodai-ai-service/README.md), with `FOODAI_AI_BASE_URL` pointing to `http://127.0.0.1:8000/predict`. Serve `frontend` over HTTP, for example `python -m http.server 5500 --bind 127.0.0.1 --directory frontend` from the repository root. This manual example assumes Spring on 8080. Use the launcher for automatic port selection. No frontend build is required. Cloudinary/JWT are private local/environment settings, never tracked defaults.

## Database and verification

- [Database bootstrap and upgrade boundaries](Database/README.md): current baseline is schema-only for a NEW staging, never an existing database. No SQL is automatically run.
- [Checkpoint status and remaining approvals](docs/mvp/CHECKPOINT.md).
- [Portable tests and guarded E2E](docs/mvp/E2E.md).
- [AI contract and model dependency](docs/mvp/AI-CONTRACT.md).

Historical E2E passed 7/7 with real services. This does not verify every later change or make the pending catalog a production-approved seed. Never point test hosts at `foodai` or reset existing staging to recreate fixtures.

## Persistence mapping

All 18 schema tables have JPA entity and Spring Data repository mappings. Foreign keys are represented with lazy relationships; no cascading writes or deletes are configured. The two tables whose primary key is also a user foreign key use `@MapsId`. MySQL `DATETIME(3)` fields map to `LocalDateTime`, `DATE` to `LocalDate`, exact decimal values to `BigDecimal`, and JSON fields to maps.

The main relationships follow the SQL foreign keys: users own their profiles, settings, goals, weight logs, recognition sessions, diary meals, and recommendation runs; foods link to categories, aliases, model classes, recognition predictions/corrections, diary snapshots, and recommendations; recognition sessions contain recognition items, diary meals contain diary items, and recommendation runs contain recommendation items. Nullable foreign keys remain optional. Relationships are deliberately unidirectional to avoid unnecessary loading and JSON cycles. No ERD file was present, so the SQL file remains the schema source of truth; its indexes, unique keys, defaults, and check constraints are preserved without duplicating them in Hibernate DDL.

| Database table | Entity | Repository |
|---|---|---|
| `users` | `User` | `UserRepository` |
| `auth_codes` | `AuthCode` | `AuthCodeRepository` |
| `user_profiles` | `UserProfile` | `UserProfileRepository` |
| `user_settings` | `UserSettings` | `UserSettingsRepository` |
| `user_goals` | `UserGoal` | `UserGoalRepository` |
| `weight_logs` | `WeightLog` | `WeightLogRepository` |
| `food_categories` | `FoodCategory` | `FoodCategoryRepository` |
| `foods` | `Food` | `FoodRepository` |
| `food_aliases` | `FoodAlias` | `FoodAliasRepository` |
| `model_food_classes` | `ModelFoodClass` | `ModelFoodClassRepository` |
| `recognition_sessions` | `RecognitionSession` | `RecognitionSessionRepository` |
| `recognition_items` | `RecognitionItem` | `RecognitionItemRepository` |
| `recognition_feedback` | `RecognitionFeedback` | `RecognitionFeedbackRepository` |
| `diary_meals` | `DiaryMeal` | `DiaryMealRepository` |
| `diary_items` | `DiaryItem` | `DiaryItemRepository` |
| `recommendation_runs` | `RecommendationRun` | `RecommendationRunRepository` |
| `recommendation_items` | `RecommendationItem` | `RecommendationItemRepository` |
| `audit_logs` | `AuditLog` | `AuditLogRepository` |

The mappings preserve the SQL ENUM values and the schema's primary-key types. Password hashes and authentication-code hashes are persistence fields only; do not return these entities directly from REST endpoints. No controllers, authentication flow, business services, or migrations are added by this database integration.

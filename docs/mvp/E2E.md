# Portable tests and real-service E2E

## No-database regression tests

From `frontend`: `npm ci --ignore-scripts`, then `npm test`. There is no frontend build step. Playwright is pinned for browser QA only. From `backend`, run the unit-only selection described in its README. Tests with real DB access are opt-in; do not enable them against an unverified database.

## Owned staging integration fixtures

The existing/shared staging must not be reset to run tests. On another developer's fresh isolated MySQL instance, separately approve the baseline and optional fixture installer described in `Database/README.md`. Afterwards read the actual identity using SELECT:

```sql
SELECT DATABASE(),@@hostname,@@port,@@server_uuid;
SELECT owner FROM _phase1_scope;
```

Set the non-secret opt-in settings `FOODAI_STAGING_HOSTNAME`, `FOODAI_STAGING_SERVER_UUID`, and `FOODAI_PHASE1_STAGING_OWNER` to those actual values. The guard compares all of them before Spring persistence starts; no machine UUID or hostname is hardcoded. `DB_URL` must exactly equal:

```text
jdbc:mysql://127.0.0.1:3306/foodai_staging?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Ho_Chi_Minh
```

Tests require `DB_USERNAME` and `DB_PASSWORD` from the developer's private configuration/environment. Never paste these into tracked files or command-line arguments. The normal local launcher already reads the ignored credentials automatically; opt-in test hosts use explicit environment credentials to prevent accidental fallback.

## Browser suites

Install Chromium once from `frontend`: `npm run browser:install`. All browser scripts use the repo's `playwright` dependency; no external audit `node_modules` is needed. Fixtures are in `frontend/tests/fixtures`, generated output in ignored `artifacts/e2e`. Optional paths: `FOODAI_E2E_FIXTURES`, `FOODAI_E2E_ARTIFACTS`.

Run selected host tests from `backend` only after guard settings and fixture ownership are verified:

| Suite | Opt-in flag | External services |
|---|---|---|
| `Phase1StagingIntegrationTest`, `NutritionEndpointIntegrationTest` | owner UUID above | MySQL; Phase 1 uses an AI HTTP stub |
| `Phase2BrowserE2EHostTest` | `FOODAI_BROWSER_E2E=true` plus scope settings | MySQL/browser; explicitly stubbed AI/storage |
| `Phase4RealYoloE2EHostTest` | `FOODAI_REAL_YOLO_E2E=true` plus scope settings | Historical exploratory YOLO/storage-adapter setup; not production storage |
| `Phase11RealServicesE2EHostTest` | `FOODAI_REAL_SERVICES_E2E=true` plus scope settings | Real Cloudinary, real FastAPI/weights, MySQL/browser |

For Phase 11, start real FastAPI separately and set `FOODAI_AI_BASE_URL` to its `/predict` endpoint (default `http://127.0.0.1:8000/predict`). Set real Cloudinary and JWT environment credentials from private local configuration. Then run `./mvnw.cmd -Dtest=Phase11RealServicesE2EHostTest test`. Browser API base URL and CORS use the host's actual random port.

Opt-in E2E creates test accounts/recognition/diary rows and may modify owned QA fixtures; it is not read-only. Do not run it during a no-write audit. No cleanup is automatic. The historical Phase 4 expectations include model-specific labels/confidences on composites; they are exploratory regressions, not accuracy benchmarks.

The checkpoint preparation changed portability and compiled tests, but did **not** rerun DB integration or browser E2E because database writes were prohibited. See CHECKPOINT.md for historical evidence versus current verification.

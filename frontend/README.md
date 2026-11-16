# FoodAI frontend

Plain HTML/CSS/classic JavaScript; no npm build is required. From the repository root:

```powershell
python -m http.server 5500 --bind 127.0.0.1 --directory frontend
```

Use http://127.0.0.1:5500 with the staging backend on localhost:8080. API base URL defaults are in `js/config/api-config.js`; the supported `window.FOODAI_API_BASE_URL` override must be set before that script loads. Ensure the origin is allowed by backend CORS.

Recognition uses the real upload API, bounded polling, explicit user confirmation and diary API persistence. Catalog comes from the backend. Nutrition absence remains NULL and is shown as unavailable, never silently converted to zero. Reload reads the diary from the API. Some non-MVP screens remain presentation-only; do not treat their demo controls as implemented endpoints.

## Tests

```powershell
npm ci --ignore-scripts
npm test
npm run browser:install
```

Unit/static tests do not write to MySQL. Playwright is pinned in package-lock.json for optional E2E, not for building or serving the frontend. Browser scripts require a verified owned-staging host and real-service configuration; see [E2E.md](../docs/mvp/E2E.md). Do not point them at the main database. Artifacts are ignored and test image provenance is in `tests/fixtures/manifest.json`.

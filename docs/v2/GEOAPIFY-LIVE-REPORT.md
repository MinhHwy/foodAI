# Geoapify live verification — 16/11/2026

Branch `duyanh_closebeta`. Production Spring Boot launcher, PlacesController/PlacesService/GeoapifyClient and real Geoapify HTTPS were used, not mock POIs. No key, bearer token, raw environment dump or raw startup logs are published.

## Local setup

The supplied key was stored only in ignored `backend/config/geoapify.local.properties`. The launcher now includes that optional private property source without reading/printing the value. Existing MySQL/Cloudinary/JWT credentials were retained. Spring Environment resolves GEOAPIFY_API_KEY from environment or this local source; the tracked application properties remain unchanged.

MySQL staging was verified by SELECT DATABASE(). An existing `example.invalid` QA account was selected read-only; no registration/login writes were performed. A short-lived local QA bearer token was generated in memory and not persisted. The test backend started with `Start-Local.ps1 -ReadOnlyCheck`, read-only pool, random port 50846 and ddl-auto=validate. Both datasource guards passed. **Startup PASS.**

## Real requests — exactly two

Public test point: Ben Thanh Market reference, latitude 10.7725, longitude 106.6980; radius 1,500 m, category all, explicit consent true. No device location was used.

| Search | HTTP | POIs | Measured end-to-end latency | Mapping validation |
|---|---|---|---|---|
| grocery | 200 | 20 | 2,000 ms | PASS |
| restaurant | 200 | 20 | 672 ms | PASS |

Public results included Chợ Bến Thành (7 m), 7-Eleven (86 m), Cheers (86 m); restaurant results included Cà Phê Tutti Frutti Frozen Yogurt (71 m), Trung Nguyen Legend (73 m), Cà Phê Journeys Sandwich Bistro (75 m). Distances are straight-line estimates, not travel distance/time or stock/menu availability.

Responses were checked for at most 20 places, unique IDs, finite in-range coordinates, distance within radius tolerance, and STRAIGHT_LINE metadata. Real provider endpoint/authentication worked with POST JSON and x-api-key header; no client fix was required. **Live Places integration PASS for both groups.**

Only two requests were made; no retries, deliberate bad-key calls or quota exhaustion. No 401/403/429 was observed. Remaining account credits/billing limits cannot be inferred from these successful requests; use the owner's provider dashboard. Error/quota handling remains covered by mocks, not forced live errors.

## Safety and limitations

No SQL writes/migration, AI changes, credential rotation, commit or push. The owned test backend's port was confirmed closed after testing. The probe encountered a Windows parent-process wait timeout during cleanup after both HTTP successes; this was a harness cleanup error, not a provider error. Evidence above is reconstructed from the successful run's sanitized console results; the harness was corrected for future evidence persistence and was not rerun to avoid extra provider calls.

Related regression results: **53 backend tests PASS, 45 frontend/schema tests PASS**; final key scan confirmed no key in tracked/untracked commit candidates and the private file remains ignored/untracked. Existing MySQL/Cloudinary/JWT preservation checks passed.

This verifies backend/proxy/provider integration, not browser GPS or live tile rendering, all geographical coverage, exact provider billing, or production readiness.

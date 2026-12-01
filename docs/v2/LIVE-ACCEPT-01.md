# LIVE-ACCEPT-01 · Guarded acceptance tooling

## Partial — Zero Provider amendment (2026-11-26)

**Implementation support only. Partial live execution is NOT READY until the QA-stage `partialAcceptance` browser export and safety evidence have been approved.** A missing export returns BLOCKED before reading the runtime manifest, spawning Java, or creating a campaign directory. Existing full mode continues to require provider policy readiness. Never set that flag true just to bypass a tile-policy blocker.

The same CLI selects the mode from private authorization `executionScope`, not from provider availability. A new separately Owner-authorized partial execution requires the following non-secret fields in addition to the existing task, approved/owner, campaign ID, expiry (at most 24 hours), READ_ONLY_STAGING scope, offline verification and private manifest requirements:

```json
{
  "executionScope": "PARTIAL_TC27_TC28_TC30_ZERO_PROVIDER",
  "scenarios": ["TC-LIVEACC-27", "TC-LIVEACC-28", "TC-LIVEACC-30"],
  "placesLimit": 4,
  "tileLimit": 160,
  "automatedPlacesLimit": 0,
  "automatedTileLimit": 0,
  "automaticRetry": false,
  "nativeAuthorized": false,
  "providerPolicyVerified": false,
  "approved": false
}
```

This fragment is not a complete authorization and authorizes nothing. Keep drafts `approved=false`. Do not alter existing credentials or materialize a plaintext manifest until the authorized runtime step requires it. No plaintext secrets in CLI arguments or reports. After QA readiness and separate Owner authorization, the existing command shape is used from foodAI:

```powershell
$env:FOODAI_WORKFLOW_PYTHON = 'D:\FoodAI\foodai-ai-service\venv\Scripts\python.exe'
$env:FOODAI_LIVE_ACCEPT_OPT_IN = 'LIVE-ACCEPT-01'
# Paths must refer to authorized owner-private inputs; do not run at implementation stage.
node tools/live-accept-01/run.cjs --live $authorizationPath $runtimeManifestPath
```

Partial scope: verified staging/read-only principal, owned backend, authentic existing QA login/bootstrap, current SQL oracle, recommendation and ingredient UI comparisons, scoped integrity and cleanup. No Nearby navigation, geolocation, map, Places or tiles. Java receives allowance0; every attempted provider dispatch must be stopped before sending and make the run FAIL, including app-swallowed/late attempts. No retry, fallback, allowance transfer or switch to full. Full ceiling4/160 and automated2/48 remain unchanged; partial0/0 does not consume them.

QA harness contract: export `partialAcceptance(options)` using the same owned-resource API as full; return normal sanitized step outcomes for `login`, `menu-contract`, `select-ingredients`. Successful whole-case evaluation additionally returns `testcaseEvidence` keyed by TC-LIVEACC-27/28/30 with `complete:true` only after every expected assertion is met. TC30 also supplies `integrityScope:'CATALOG_PROJECTION_ONLY'` and `bootstrapReadOnlyVerified:true`. These flags describe tested evidence, not permission to skip assertions. Missing whole-case evidence returns BLOCKED even when components passed. The runner still performs its own identity and before/after integrity checks. `providerAttempt()` must be called by the QA network deny handler for every external/Places attempt before aborting it; `reserveTile()` also denies partial tiles. Both latch a FAIL even if the application catches the rejection. Gate unexpected origins/redirects/popups before dispatch, block service workers, and do not enable external fonts/CDNs to make a failing partial test pass.

Metadata distinguishes `PARTIAL — ZERO PROVIDER` and `FULL`, selected scenarios, deferred `NOT RUN`, observed counters, blocked attempts and integrity scope. Observed IPC counters alone do not prove whole-process egress isolation. No case-level or whole-DB claim is allowed from those counters alone. An unexpected JVM provider event is a FAIL, not a valid zero-provider run.

TC27 needs actual datasource identity/grants/roles plus QA ownership/rows; DPAPI decrypt or Hikari flags alone are insufficient. TC28 needs current SQL/API/UI arithmetic and ingredient/provenance/null comparisons. TC30 needs real permission/binding, existing profile/settings and /me side-effect evidence, plus scoped before/after integrity. `CATALOG_PROJECTION_ONLY` is not a claim that every database row is unchanged. Missing evidence keeps a whole testcase Pending/BLOCKED; component successes do not substitute for it.

TC29/31/32/33/34 remain Pending; partial success never grants full acceptance/release readiness. Native devices and genuine tiles remain mandatory release blockers. R-H1/R-H2, independent bounded cleanup and report fallback/exit semantics remain mandatory. No DB/user/schema/provisioning changes are authorized by this mode.

Implementation stage, 2026-11-25. Requirement/plan: `D:/FoodAI/work/LIVE-ACCEPT-01/`. This tooling does not certify live acceptance. Database, Geoapify, tiles and real devices have **not been exercised** during implementation.

## Boundaries

Existing application APIs, auth, source code, local credentials, Start-Local.ps1, historical harnesses and workflow stay unchanged. This task adds a standalone QA launcher, Node support modules and offline unit tests. Browser integration belongs to the later workflow test stage in existing `places-browser.cjs`/`geolocation-browser.cjs`; do not add test code to support tooling to bypass that restriction.

No migrations, account/profile/settings creation, catalog imports, DB grants, production access, OS/network changes or artificial data in staging. Do not use Phase1/11 hosts as a read-only substitute: they have write paths.

## Offline use

From repository root:

```powershell
node tools/live-accept-01/run.cjs --help
node --test --test-isolation=none tools/live-accept-01/support.test.cjs
```

Imports/help do not read private configuration or connect to services. Unit samples are synthetic and never imported into a catalog. Node's process isolation may need execution permission in restricted sandboxes; do not weaken assertions for EPERM.

Compile `backend/config/LiveAcceptanceLauncher.java` against `backend/target/classes` and Maven's existing runtime classpath into ignored `backend/target/local-live-accept`. Resolve the classpath using Maven offline compile/dependency tooling when needed, never guess a MySQL executable or JAR path. The standalone `offline-check` operation unit-checks the actual counted wrapper using an explicit non-network fake delegate, URL refusal, attempt cap and authorization expiry. It does **not** verify JDBC, grants, schema or Spring bean wiring/startup.

## Live is deliberately gated

The runner currently refuses live execution until the workflow test gate permits it and the QA harness exports `liveAcceptance`. That export is intentionally absent during implementation. Do not create it before test stage. No instruction here grants live execution permission.

Future QA invocation shape (only after separate authorization and offline integration verification):

```text
FOODAI_LIVE_ACCEPT_OPT_IN=LIVE-ACCEPT-01
node tools/live-accept-01/run.cjs --live <private-authorization-file> <private-manifest-file>
```

These are placeholder paths, not commands to execute during implementation. Never put credential values on the command line, in tracked files, screenshots, chat or reports. The owner must supply the authorization independently; a self-created JSON object is not evidence of human permission. Reuse existing valid private inputs, do not generate/change secrets.

Authorization fields: task, approved, scope=READ_ONLY_STAGING, campaignId, authorizedBy, expiresAt (at most24h), placesLimit=4, tileLimit=160, offlineVerified and providerPolicyVerified. They describe permission/evidence confirmed by the operator, not automatic proof that a service works. QA must verify the referenced offline evidence and owner decision before execution.

Private manifest fields: dbUrl (exact staging URL from docs/mvp/E2E.md), dbUsername/dbPassword, expected hostname/serverUuid/owner from an independent trusted source, designated qaEmail/qaPassword/qaOwned, nonce, ddlAuto=validate, sqlInit=never, optional region. Input is bounded JSON and passed to Java via stdin, not argv or an on-disk temporary secret file. The runner generates its own run nonce after manifest validation.

Use a designated existing QA account only. Never discover it by scanning users/password hashes. ACTIVE/profile/settings/ownership and real SELECT-only permissions of both SQL and backend principals are mandatory. GET /me can save missing profile/settings: missing rows must block **before** browser bootstrap, not trigger setup.

Private local files must already exist; the QA launcher does not call Start-Local's new-key branch. Spring reads its existing private locations and retains valid JWT/Cloudinary/Geoapify configuration. Application signing keys are not read by the Node tooling or used to fabricate JWTs.

## Safety guard and limitations

- Only 127.0.0.1:3306/foodai_staging, with exact JDBC configuration; verify DATABASE()/hostname/port/server UUID and _phase1_scope ownership.
- Verify ordinary schema SELECT grants and USAGE; write/admin/global SELECT/EXECUTE/grant option/roles/mandatory roles or ambiguous grant syntax block. The initial policy intentionally refuses some legitimate column/table/role-based read-only setups rather than guessing effective permissions. Do not change credentials/GRANT to satisfy a test without separate authorization.
- Standalone Java has verify, snapshot and owned launch modes; there is no arbitrary SQL mode. Permission guards use read-only metadata/SHOW GRANTS, not trial DML/rollback tests. Snapshot uses JDBC read-only transaction control and rolls back the read transaction; it does not roll back data changes.
- Owned launch checks effective Spring configuration and the actual DataSource. Binding uses run nonce, direct child PID, selected port and private stdout IPC. HTTP 200 or a reused random backend URL is insufficient.
- QA-only counted Geoapify delegate calls the actual existing client; it does not replace provider results. Counter/wiring, actual Spring/JDBC behavior and network observability remain unverified until authorized integration tests.
- Catalog snapshots are bounded projections of recipes/ingredients/steps/references, not SELECT * of user data. NULL/unknown mass/raw-cooked mismatches remain unknown; oracle uses rational decimals and independent SQL values. No fixed five-recipe or UNKNOWN expectation.
- Integrity checks cover the selected catalog projection. They do not prove every staging table remained unchanged. Shared catalog drift blocks the comparison instead of altering expected values. DB permissions remain the write boundary.

## QA integration contract

The future `places-browser.cjs` export `liveAcceptance(options)` receives verified backendOrigin, private QA credentials, publicGps, Playwright Chromium, scoped snapshot, verifyMenu, reserveTile, budget and registerCleanup. It must not write private options to disk/stdout. Default fixture mode must remain isolated/offline; import cannot start the server/browser.

It must return a structured status, raw exitCode and nonempty cases list. The parent accepts only PASS/exit0/all cases PASS; missing/empty/contradictory receipts or nonzero exit cannot become success. BLOCKED/exit2 remains nonzero. Throw original assertion failures so parent preserves the root category; arbitrary error payloads are never exported.

QA must register each owned browser/context/server cleanup independently, enforce real tile counters across pages/redirects, compare UI fields against actual API and SQL oracle, mask account UI **before** screenshots, and collect sanitized scenario records. Do not route.fulfill Places/tiles/auth in live mode. Unexpected backend routes, HTTP errors and attempted traffic before consent must be tested; expected lifecycle cancellations stay distinguishable from transport errors.

This support runner currently orchestrates the automated browser phase only. Manual desktop/phone consumers, remote inspection/access, persistent campaign handoff and the complete raw-process fault matrix belong to stage test and must be proven there; they are not claimed implemented by the support library or unit PASS. If they require changes to tooling files, request reopen implement, never edit them from QA.

## Budget and device acceptance

One separately approved campaign: browser2 Places/48 tiles, DESK1/48, PHONE1/64; total4 Places/160 tiles. Count attempts before dispatch, failures/timeouts/redirects too; do not infer upstream attempts from successful responses. No automatic retry or new campaign to reset a failed run. An exclusive campaign evidence directory prevents blind rerun; ambiguous termination/accounting blocks continuation. The operator must approve any new campaign/request allowance.

The automated positive searches are grocery/all radius1500 then supermarket radius1000, at public Bến Thành coordinates. No restaurant/US02. Empty/error does not cause an extra search; POI-dependent steps are BLOCKED. Tile ceilings are safety bounds, not provider free-tier entitlements; validate demand offline and policy/remaining quota independently before live.

Minimum device matrix from approved requirement: actual desktop/laptop with Chrome/Edge and keyboard + existing NVDA/VoiceOver; one real Android Chrome TalkBack **or** iOS Safari VoiceOver phone. Record actual OS/browser/AT/version/viewport. The other platform stays unverified. Emulated320/390/768/1280px and simulated GPS do not establish native permission/accessibility PASS.

Manual checklist: native Allow/Deny/Revoke; provider consent; unavailable/timeout when safely reproducible; cross-tab token replacement/removal/logout with pending/late responses; touch/list/marker/popup/Directions; keyboard/focus/screen-reader labels; orientation/safe area/text zoom; destination-only Google Maps web/app navigation with no JWT/user-origin coordinates. Unsupported/unavailable cases retain Pending/BLOCKED.

Phone needs an already authorized secure staging origin and observation sufficient to enforce tile/upstream counters. Do not open firewall/ports, change DNS, install certificates/AT or alter network settings. Missing access/observer/device/permission means BLOCKED. Personal GPS requires the tester's specific consent, is ephemeral, and is never persisted; choose a permitted public test location when possible.

## Outcomes and evidence

Raw exit0 only for selected cases PASS plus successful integrity/cleanup/report; exit1 FAIL; exit2 missing precondition/BLOCKED. Root failure survives secondary cleanup/report errors. Cleanup is attempted independently with finite deadlines; a passing scenario plus cleanup failure is FAIL. Report-write failure falls back to sanitized stdout and stays FAIL; stdout failure also stays nonzero.

Each run uses a new exclusive campaign directory under `work/LIVE-ACCEPT-01/evidence`, report/metadata and redacted hashes/counters. No raw backend logs, authorization payloads, account identifiers, headers, provider bodies, personal tile coordinates or arbitrary exception messages are exported. Screenshot/HAR/video redaction requires QA review; HAR/raw traces are not enabled by default.

Actual live staging identity, least-privilege account availability, SQL-to-API flow, real provider/tiles, raw exit/resource behavior under the full browser matrix and real-device evidence are **NOT RUN** in implementation. Workflow completion and unit PASS must not be presented as release READY.

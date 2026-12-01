# Local frontend bootstrap assets

FRONTEND-ASSETS-01 replaces Google Fonts and unpkg bootstrap requests with original local assets. No build is required. `frontend/index.html` loads `css/fonts.css` before the existing stylesheet and loads the pinned Lucide UMD script with `defer` in its original position. The two Google Fonts preconnects are removed. Existing typography stacks, application JavaScript, Leaflet and provider configuration are unchanged.

## Sources and license

Authoritative machine-readable provenance and SHA256 values: [`frontend/vendor/BOOTSTRAP-ASSETS.json`](../../frontend/vendor/BOOTSTRAP-ASSETS.json). File timestamps describe acquisition, not a release or browser acceptance.

| Asset | Immutable source | Destination / license |
|---|---|---|
| Inter normal variable TTF | google/fonts commit `0b58fb370093f9a9f4ff785d94405710b79de67c`, `ofl/inter/Inter[opsz,wght].ttf` | `vendor/fonts/inter/Inter-normal-variable.ttf`; paired `OFL.txt` |
| Plus Jakarta Sans normal variable TTF | google/fonts commit `25a276f3bd3151971e8af3d56f43c9f9a168ee07`, `ofl/plusjakartasans/PlusJakartaSans[wght].ttf` | `vendor/fonts/plus-jakarta-sans/PlusJakartaSans-normal-variable.ttf`; paired `OFL.txt` |
| Lucide0.468.0 UMD | `https://registry.npmjs.org/lucide/-/lucide-0.468.0.tgz`, integrity pinned below, member `package/dist/umd/lucide.min.js` | `vendor/lucide/lucide-0.468.0.min.js`; original distribution `LICENSE` |

Lucide archive SRI:

```text
sha512-UFbgwji/ZnAV7iTTE4jujyTV7J95AILKyATDUrqOJrMcUGfXvGjw3c1mcuHZUX2oJfkrAGU9KoxkrLQk2jjtiA==
```

Fonts are SIL Open Font License1.1. Preserve each exact-revision copyright/license, do not sell fonts on their own or remove notices, and review reserved-name conditions before any future modification. This task does not modify or subset fonts; destination filenames differ but internal family names and binary bytes are retained. Lucide is distributed under ISC with its Feather/MIT copyright attribution; retain the complete supplied license and bundle header. These licenses apply to the assets, not to all FoodAI code.

Acquisition verified the original font/license Git blob hashes and sizes against approved metadata, and the Lucide archive SHA512 before reading regular-file bundle/license members. Git blob SHA1 uses the Git `blob <size>\0` header and is distinct from file SHA256. SHA256 was then calculated for every retained file. No npm lifecycle script, font conversion or binary modification was used.

## Font configuration and limits

Local CSS exposes normal Inter400/500/600/700 and Plus Jakarta Sans400/500/600/700/800 using variable ranges and `font-display: swap`. There is no `local()` system-font source, remote fallback or Unicode subsetting. Runtime browser fallback may still occur on a real load failure and must be reported as a failed local-font check.

Actual binary metadata:

- Inter name `Inter`, Regular, version `4.001;git-66647c0bb`; wght100–900/default400, opsz14–32/default14,2048 units/em; hhea ascent1984/descent-494/lineGap0.
- Plus Jakarta Sans name `Plus Jakarta Sans`, Regular, version `2.071;gftools[0.9.30]`; wght200–800/default400,1000 units/em; hhea ascent1038/descent-222/lineGap0.
- Both include all237 codepoints in the tested ASCII/Vietnamese precomposed and combining-mark repertoire; full cmap counts2849/721. This is binary coverage evidence, not proof of browser shaping, visual equivalence or every Unicode script.

Inter optical sizing is not overridden. A different revision from the mutable historical Google Fonts service can have different metrics/shaping. Browser load/decode, glyph rendering, actual fonts used, line breaks and visual/layout equivalence remain QA requirements. A historical screenshot without font readiness/version provenance is not a trusted font baseline. Fonts are ~1.05MB combined; no WOFF2 conversion is included in this task.

## Offline verification

From `foodAI/frontend`, after the project dependencies and Python environment already exist:

```powershell
# Optional override to the existing Python interpreter with fontTools; never install silently.
$env:FOODAI_WORKFLOW_PYTHON = 'D:\FoodAI\foodai-ai-service\venv\Scripts\python.exe'
node --test tests/bootstrap-assets.test.cjs
npm test
```

The font test otherwise resolves `../foodai-ai-service/venv/Scripts/python.exe` relative to the repository, invokes fontTools read-only, and fails if the environment is unavailable. No test fetches upstream dependencies. Tests validate actual hashes against independent pinned identities, licenses, local HTML/CSS resource closure, family/normal/weights/swap, UMD API/icon definitions, Vietnamese cmap/metrics and negative corrupt/missing/mutable references. The Leaflet legacy `#default#VML` CSS fragment is not a network asset.

No package/lockfile or npm script changed, so the new asset unit suite must be run explicitly in addition to the existing `npm test` suite. No browser execution is part of implementation verification. The test-stage asset mode belongs in the existing `frontend/tests/places-browser.cjs`, with actual local font/icon HTTP bytes and local API fixtures. Existing Google/unpkg mocks in legacy fixture modes cannot establish asset acceptance. Reject external requests before dispatch and inspect cold contexts, reload, scripts, fonts, redirects/workers/popups/preconnect; do not weaken zero-provider guards.

QA must cover Chromium/Firefox/WebKit,320/390/768/desktop layouts, icons after rerender/route transitions, Vietnamese shaping, Directions320px, REC/US01/session cleanup and Maps fixtures. Provider APIs and actual MySQL are not needed. Missing engines or trustworthy visual baseline remain explicitly Pending/BLOCKED; browser emulation does not certify real devices.

## Controlled updates

1. Obtain an approved requirement/plan/scope for any changed versions, paths or font transformations; do not use latest/main as a pin.
2. Record exact upstream commit/file or content-bound archive version, paired license and independent expected content identity before acquisition. Preserve the existing working tree and refuse unexpected destination collisions.
3. Acquire bounded HTTPS content into private task evidence/staging with explicit permission. Validate response, size, Git/SRI identity and license before using bytes. For archives, reject duplicate/path-traversal/link entries and read only reviewed members. Do not extract-all or run dependency scripts.
4. Recompute SHA256 and font metadata, update the manifest, independent test pins and documentation together after review. Never change a checksum merely to make a failing test pass.
5. Run offline unit and approved browser regressions; record raw exits and visual limitations. Do not auto-update assets at application startup or during tests.

Serve index, CSS and vendor files as one coherent deployment; verify TTF MIME/decode and cache behavior in the actual serving environment during QA. No system font installation, server proxy/cache, DNS settings or browser networking workaround is necessary or authorized by this document.

## Dependency handoff

This implementation does not close LIVE-ACCEPT-01 ZP-B01, change its46 Pass/0 Fail/8 Pending baseline, authorization or provider budgets. After asset QA/review approval, Owner can authorize re-verification of the actual local bootstrap and current source/approval dependencies before resuming LIVE-ACCEPT-01. Never reuse stale hashes as new evidence. Live tiles/native acceptance and release readiness remain separate.

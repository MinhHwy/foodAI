# MAP-07 — Implementation checkpoints

## MAP-07-PRE · Stage4 helper core · 2026-11-19

**Developer verification PASS; browser integration pending.** Stage4 implements only the QA helper core, unit tests and registration. `frontend/tests/places-browser.cjs` is unchanged: M1 is **not yet fixed in the real browser harness**. PRE is not accepted and US01/US02 have not started. Stage5 must integrate the core after implementation approval and prove assertion parity/isolation with Chromium + real Leaflet and labeled network fixtures.

### Files and boundaries

- `frontend/tests/helpers/places-scenarios.cjs`: dependency-injected QA coordinator, fixture cloning, bounded setup/steps/screenshot/cleanup, FAIL/BLOCKED, argument parsing and report outcomes.
- `frontend/tests/places-scenarios.test.cjs`: 20 unit tests with synthetic callbacks/resources, no browser or database.
- `frontend/package.json`: adds the unit suite without removing existing tests or changing dependencies.
- This document; detailed workflow/evidence are in `D:/FoodAI/work/MAP-07-PRE/`.

No application JS/CSS/HTML, backend, DB, AI Service, credentials, system/network settings or existing browser suites were changed. No commit/push/merge or automatic approval.

### Core interface for stage5 integration

`createFixture(defaults)` deep-clones cloneable fixture data. Do not put live Playwright objects, functions or credentials in defaults. Every scenario gets a new state/resources object. All browser adapters stay in the integration-test harness; the helper imports no Playwright or HTTP client.

`runSuite(scenarios, adapters)` accepts:

- Scenario: unique lowercase/hyphen `id`, optional `name`, optional cloneable `defaults`, optional async `setup(context)` and nonempty `steps: [{id, name?, run(context)}]`. Step IDs are unique inside a scenario; `setup` is reserved.
- Context: `state`, `resources`, `signal`, and `onCleanup(dispose)`. `createResources(context, scenarioId)` mutates only that context's resources and registers cleanup as each resource becomes owned; its return value is not used.
- Adapters: optional `createResources`, `screenshot(context, failureCopy)`, CLI `args`, and bounded timeouts: `stepTimeoutMs` default10000, `cleanupTimeoutMs` default2000, `screenshotTimeoutMs` default2000; integer1–60000.
- Cleanup runs LIFO: register context close first; register pending-route settlement/clock restoration afterwards so those are attempted before close. Every registered cleanup is attempted even after another fails. Partial setup cleanup and setup-timeout outcomes are supported.

Adapters **must** register owned resources before yielding, observe AbortSignal/cancel their pending callbacks and avoid creating resources after cancellation. JavaScript promises cannot be forcibly terminated; a timeout bounds the coordinator's wait, not arbitrary adapter code. Stage5 must exercise actual Playwright route/context cancellation; unit doubles do not prove browser resource cleanup.

Setup/step error produces one root FAIL, aborts the signal and marks later steps in that scenario BLOCKED with `blockedBy` root ID; dependent callbacks are not invoked. The next scenario has a new state/resources context. Screenshot errors and cleanup errors are secondary records and cannot overwrite root failure. Even if all steps pass, cleanup errors make the overall outcome nonzero. No screenshot adapter produces an honest unavailable reason, not a fabricated image.

Returned report retains `cases`, `errors`, `queryCount`, `tileCount`, explicit fixture labels and `database:false`; it also contains per-scenario results, PASS/FAIL/BLOCKED counts and `exitCode`. `state.queries` and `state.tileCount` provide optional per-scenario telemetry. Every case has scenario/step IDs and a stable root link when blocked. Results contain no live resource objects, but error messages remain adapter-provided text (bounded to2000 characters); adapters must use sanitized QA messages, never raw authenticated requests or real secrets.

`publishReport(report, write)` passes a detached report snapshot to an injected writer. A write failure is returned as `reportWritten:false`, `exitCode:1` and a report-phase error, preserving root cases. It does not itself write files or log secret values. An integration caller must print/retain an appropriate sanitized failure and set process exit code from the final report; a resolved Promise does not mean PASS. Writer must finish or fail within its own bounded resource contract.

### CLI core and failure expectations

`parseOptions(args, scenarioIds)` supports `--list`, `--scenario=<id>`, `--order=canonical|reverse`, `--fault=setup:<id>` and `--fault=step:<id>`. Unknown/duplicate options, unknown IDs, invalid combinations and fault targets outside selection are rejected before resources are created. List mode performs no setup. Step injection targets the first declared step of its scenario; setup injection runs after the resource factory so cleanup can be exercised.

**These flags are not yet wired into `places-browser.cjs`. Do not run the browser commands with these flags until stage5 integration.** Unit tests call the helper directly. A fault-injected report still has exitCode1; unit tests check the exact expected root/BLOCKED/PASS/error set. Stage5's outer browser negative checks must also verify child process exit and unexpected failures; no fault mode automatically turns errors green.

### Verification and evidence

| Check | Actual result |
|---|---|
| Strict regression on actual extracted legacy `step()` before helper changes | Expected FAIL, exit1: dependentCalls=1 instead of0; stored `implement-P1-fail-before.log` |
| New helper unit suite, initial pass | 18 PASS, then extended for screenshot/setup timeout paths |
| Full final `npm test` including additional cases | **101 PASS / 0 FAIL / 0 SKIP / 0 cancelled**, including20 helper tests and81 existing frontend/schema/unit tests |
| Sandbox subprocess limitation | Initial Node runner blocked spawn EPERM; rerun with permission succeeded; original failure log retained |
| Browser harness/refactor, standalone/reverse/fault browser matrix | **NOT RUN / NOT IMPLEMENTED**, reserved for stage5 |
| Live Geoapify/FOSSGIS/DB verification | NOT RUN; no provider requests or DB access in this implementation |

Core pass-after demonstrates the new coordinator's behavior under unit doubles, **not** a repaired legacy harness. The old strict regression remains expected to fail until the integration runner is replaced. Do not remove that baseline evidence or call the diagnostic's exit0 a passing regression.

### Assertion inventory and next QA checkpoint

Stage4 recorded the working-tree baseline source hash and **111 `assert.*` occurrences**, **23 group declarations** (22 normal + before-only), plus51 loop/browser-predicate source lines, in `work/MAP-07-PRE/evidence/assertion-inventory.json`. This is a source-occurrence inventory, not111 independent test cases. Stage5 must explicitly map each occurrence and nested predicate/loop variant to new scenario/step/source/evidence. Mapping status is BASELINE_ONLY until that manual parity review is done. No source count alone proves equivalent test coverage.

After approval of `04-impl-notes.md`, stage5 can modify the integration-test file, reuse the reviewed core, preserve old labels/evidence paths and add the standalone/reverse/fault matrix. If helper/package/unit code needs changes during QA, stop and request reopen implement instead of editing outside the integration-test role. QA workbook and `05-test-report.md` are also deferred. PRE review/acceptance must be approved before US01; US02 remains behind US01.

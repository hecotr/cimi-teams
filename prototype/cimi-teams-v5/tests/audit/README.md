# V5 control audit

The Chinese product report is indexed in [the product documentation](../../../../docs/product/Cimi_Teams_V5_逐项验收.md). The HTML report is a standalone file. It does not require any running services.

## What is counted

Run commands from `prototype/cimi-teams-v5` with the project's dependencies and Chrome installed. The scripts use the existing Playwright launcher.

- `inventory.mjs` walks the JSX call sites. Each source ID contains the file stem, line and column. The three module PSV files provide screen, requirement, location, label, steps, expected effect and boundary for each ID. Check the mapping after any source change. The C numbers in the report are snapshot positions.
- `mark.mjs` injects identifiers in memory for test-only builds under `test-results/audit`. The shipping page and the committed offline reference are not instrumented.
- `observe.mjs` records rendered controls and input events. A rendered element can be outside the current viewport. A recorded event alone is not a business assertion.
- `explore.mjs` compares the current offline build to the committed reference. It uses programmatic DOM activation in independent browser contexts, fixed time, seeded randomness, a test clipboard and a bounded path search. It compares visible text, active states, values and navigation. It does not exercise real services.
- `confirm.mjs` enumerates the shared confirmation helper. Inline confirmation and form actions are also tracked in the source inventory.
- `requirements.psv`, `surfaces.psv`, `branches.psv`, `confirms.psv` and `fixes.psv` contain the reviewed audit criteria and decisions for this snapshot.

## Offline evidence

```sh
node tests/audit/inventory.mjs
node tests/audit/mark.mjs
node tests/audit/replay.mjs offline > test-results/audit/offline.log
npm run build -- --outDir test-results/offline
node tests/parity.mjs
node tests/audit/explore.mjs
node tests/audit/release.mjs
node tests/audit/recheck.mjs
node tests/audit/edges.mjs
node tests/audit/more-conversation.mjs
node tests/audit/more-delivery.mjs
node tests/audit/more-operations.mjs
```

## Local integration evidence

Use a separate local fixture database, files, Kafka, Redis, Java and Worker. Serve the marked live build at `http://127.0.0.1:5187/` with the test gateway and seeded local accounts. The tests write real local fixtures. Never use an employee or production environment. The 5186 user-facing instance is separate.

Run `node tests/audit/replay.mjs live > test-results/audit/live.log`, then `node tests/audit/replay.mjs session > test-results/audit/session.log`. Set the shell variable `batch` to the new business run directory name printed on success. The handoff test needs the shared channel from that batch. The delivery recovery test reads the pending multi-artifact task from the extra task check.

```sh
node tests/audit/handoff.mjs "$batch"
node tests/audit/geometry.mjs "$batch"
node tests/audit/task-extra.mjs "$batch"
node tests/audit/connected-delivery.mjs
node tests/audit/connected-operations.mjs "$batch"
node tests/audit/connected-conversation.mjs
CIMI_URL=http://127.0.0.1:5187 node tests/readback.mjs "$batch"
```

The connected conversation script identifies mock responses in the results. Delivery recovery injects a read failure, then verifies an actual successful read. The connected operations script leaves its own temporary rule paused. The service version checks only update the offline example.

## Regenerating and inspecting the report

The assembly step expects the local evidence from the preceding steps. It reads the blueprint and control maps, validates joins and emits a self-contained HTML report and local structured data for workbook export. The HTML template is not the report. Workbook delivery is a separate snapshot of the same records.

```sh
node tests/audit/build-report.mjs
node tests/audit/check-report.mjs
```

The report check opens a local file at three viewport widths, tests all chapters and drawers, checks filtering, pagination, navigation, CSV export and both image states, and decodes the 58 embedded PNG files. The readback check requires the isolated service stack to be running. The finished artifacts do not.

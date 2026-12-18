# Tasks

## 1. Silence threshold in the driver contract

- [x] 1.1 Add the required method `silent_after_millis()` to `Driver` in `core/driver`, documented
  as in design decision 4; relay it in `AnyDriver`; return 10 000 ms from the Thermomix Sensor
  driver, with a comment that gives the measured gaps (1.32 s, 4.05 s, and 1.08 s outside the
  loss of the out-of-reach recording) and the 5 s status timeout of the design's risks; name the
  threshold in the `rotisseur-driver` row of
  `docs/ARCHITECTURE.md` — verify: `just core-test` passes, including the RISC-V build of
  `rotisseur-core`
- [x] 1.2 Test the `probe-drivers` scenario "Every recorded frame file" in `core/rotisseur/tests/`,
  over every driver of `DRIVERS` and every file of `recording_fixtures()` that `rotisseur-testkit`
  does not name as out of reach, gaps measured on the
  `received_at` of the channels measured by the probe, up to the disconnection — verify: the test
  passes, and fails when the Thermomix Sensor threshold is set to 4 000 ms

- [x] 1.3 Add `2026-12-18-out-of-reach.jsonl` to `probes/thermomix-sensor/fixtures/`, as the
  maintainer reviewed it, with its row in the fixtures README; name it in `rotisseur-testkit` as
  an out-of-reach recording, with the function that leaves those out of `recording_fixtures()` —
  verify: `just core-test` passes, the bindings tests replaying it too
- [x] 1.4 In the Thermomix Sensor driver, a status frame whose byte 0 marks the probe out of reach
  brings no temperature, clears the signal and keeps the cook status — verify: tests in
  `core/drivers/thermomix-sensor/tests/` for "Probe out of the charger's reach" and "Probe back
  within reach" on the new recording, and the existing scenarios unchanged
- [x] 1.5 Record the out-of-reach behaviour: `docs/research/2026-12-18-out-of-reach.md`, and
  `docs/PROTOCOL.md` § 1, § 1.1 (clean sources only), § 4.2 byte 0 and § 6 questions 2 and 4 —
  verify: `just lint-md` and `just check-links` pass

## 2. Link state crate

- [x] 2.1 Create `core/link/` (`rotisseur-link`): workspace member and workspace dependency,
  `no_std`, the workspace's lints, depending on `rotisseur-model` and `rotisseur-driver`, with
  `rotisseur-testkit` and the Thermomix Sensor driver as dev-dependencies; `rotisseur-core`
  depends on it and re-exports it as `link` — verify: `just core-test` passes, including
  `cargo deny`, the RISC-V build and the architecture test unchanged, which fails if the crate
  names the Thermomix Sensor driver as a normal dependency
- [x] 2.2 `LinkState` and `LinkTracker` with the API of design decision 5, `state` deciding in
  the order of decision 3, with that order in a comment — verify: tests in `core/link/tests/`, on
  the test clock, for "Damaged frames only", "Frame from the charger alone", "Before the first
  readings", "First readings", "Connection goes quiet", "Connection that never brings readings",
  "Reconnection while docked", "Probe taken out again", "Reconnection that brings nothing after
  docking", "Connection that ends before any reading", "Reconnection that brings nothing",
  "Readings resume", "Probe docked after a loss" and "Reconnections without readings"
- [x] 2.3 Replay the recorded files through the Thermomix Sensor driver into a `LinkTracker` —
  verify: tests for "Every recorded session ends docked" (state asked at every frame and at the
  disconnection, on every file within reach), "Probe taken out of reach on an open connection"
  (the out-of-reach recording, state asked at every frame, at the threshold edges and at the
  disconnection), "Disconnection mid-cook" (the TM7 cook cut at 1000 s) and "Same answers on
  replay" (every file of `recording_fixtures()`)
- [x] 2.4 Name the link state, heard, silent and lost in `CONTEXT.md`, next to "Docked"; add
  `rotisseur-link` to the graph and the table of `docs/ARCHITECTURE.md` — verify: `just lint-md`
  and `just check-links` pass, and every term the specs of `link-state` use is in `CONTEXT.md`

## 3. Integration

- [x] 3.1 `just check` passes — verify: CI gate green on the pull request
- [x] 3.2 Stage 3 exit check (a complete real cook followed on a physical phone, with the
  notification and alerts): not reachable from the core alone; `add-android-direct-mode` owns it,
  and uses the link state for background following (step 7) and the probe lost alert (step 9) —
  verify: the pull request description says so

## Workflow follow-up

- `add-android-direct-mode` (steps 7 and 9) and `add-esphome-gateway` (stage 4) refer to
  `link-state` when they are taken up, in their own sessions.

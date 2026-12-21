# Tasks

## 1. The target reached rule in the model

- [x] 1.1 Add to `CookState` in `core/model` the method of design decision 3, which says whether
  a cook that had reached its target still counts as done in this state, documented with the
  states that set, keep and clear it; make `CookProgress` call it instead of its own `match` —
  verify: a test in `core/model/tests/` over every `CookState`, and the `cook-progress` tests
  unchanged and green

## 2. Cook events crate

- [x] 2.1 Create `core/cook-events/` (`rotisseur-cook-events`): workspace member and workspace
  dependency, `no_std`, the workspace's lints, depending on `rotisseur-model` and
  `rotisseur-link`, with `rotisseur-driver`, `rotisseur-testkit` and the Thermomix Sensor driver
  as dev-dependencies; `rotisseur-core` depends on it and re-exports it as `cook_events` — verify:
  `just core-test` passes, including `cargo deny`, the RISC-V build and the architecture test
  unchanged
- [x] 2.2 `CookEvent`, `CookSummary` and `CookEvents` with the API of design decision 1:
  `on_snapshot` following the cook as in decisions 4, 6 and 7, `on_snapshot` and `tick` deciding
  probe lost and found as in decision 5, each returning the events it raised in the order of
  decision 1, the 60 s threshold a named constant — verify: tests in `core/cook-events/tests/`, on
  the test clock, for "Called again", "Restart after the target", "Unknown state after the target",
  "Back to cooking after the target", "Probe unheard during cooking", "Silent on an open
  connection", "Probe heard before the cook", "Probe never heard", "Probe docked", "Probe taken out
  of its charger", "Probe heard again", "Probe docked after the loss", "Cook ended during the loss",
  "Target set then cleared", "Ended then idle", "Cook stopped before the target", "Restart after the
  target, then the end" and "Back to cooking after the target, then the end"
- [x] 2.3 Replay the recorded files through the Thermomix Sensor driver into a `LinkTracker` and
  `CookEvents` — verify: tests for "Recorded cook reaching its target", "Recorded time to target
  at the target", "Recorded cook ended" and "Recorded cook summary" (the TM7 cook, `on_snapshot`
  after every frame and `tick` every second, no other event) and "Probe out of reach without a
  cook" (the out-of-reach recording, `tick` every second of the test clock)
- [x] 2.4 Name the cook event in `CONTEXT.md`, next to "Cook"; add `rotisseur-cook-events` to the
  graph and the table of `docs/ARCHITECTURE.md` — verify: `just lint-md` and `just check-links`
  pass, and every term the `cook-events` spec uses is in `CONTEXT.md`

## 3. Documents the change touches

- [x] 3.1 Add to `docs/PROTOCOL.md` § 6 the open question of design decision 8: whether the probe
  or its charger signals a core far past the target, what the recorded cook shows, and the bench
  test that would answer it; add the test to the protocol follow-ups of `docs/ROADMAP.md` —
  verify: `just lint-md` and `just check-links` pass
- [x] 3.2 In `docs/UX.md`, the cook ended summary shows the peak core instead of the final core:
  C7's tiles and their French strings ("Cœur max"), and E8's example from the recorded cook, "65 °C
  reached in 27 min · peak core 70 °C / 65 °C atteints en 27 min · cœur max 70 °C", with a line
  for a summary without a time to target, its wording reviewed by the maintainer — verify:
  `just lint-md` passes, and no "final core" or "cœur final" is left in `docs/UX.md`
- [x] 3.3 Cut `add-android-cook-notifications`'s `cook-alerts` delta down to how the app alerts,
  referring to `cook-events` for when — verify: `openspec validate add-android-cook-notifications
  --strict` passes, and the delta holds no threshold or once-only rule of its own

## 4. Integration

- [x] 4.1 `just check` passes — verify: CI gate green on the pull request
- [x] 4.2 Stage 3 exit check (a complete real cook followed on a physical phone, with the
  notification and alerts): not reachable from the core alone; `add-android-release` owns it;
  `add-android-background-following` takes the cook events in with the followed probe (task 1.1),
  and `add-android-cook-notifications` with the alerts (task 2.1) — verify: the pull request
  description says so

## Workflow follow-up

- `add-android-background-following` (task 1.1's followed probe), `add-android-cook-notifications`
  (task 2.1) and `add-esphome-gateway` (stage 4) refer to `cook-events` when they are taken up, in
  their own sessions.
- The Android work brings `android/ui` in line with `docs/UX.md`: D5's "Waiting for the probe… /
  En attente de la sonde…" (string `reconnecting_title`, still "Reconnecting…"), D6 and E7's "No
  signal from the probe. / Aucun signal de la sonde." with no duration (string `probe_lost_text`,
  still "No signal for %1$s."), and the 27 min of E8's example (the component sheet shows 28 min).

# Tasks

## 1. Frame problems in the core

- [x] 1.1 The driver contract: `FrameContent` with its names, `FrameError::code()`, the required
  `Driver::frame_content` — verify: `just core-test` passes
- [x] 1.2 The module `frame_problems`: `FrameHealth`, `FrameProblem`, the threshold, its display —
  verify: tests on sequences of results cover the threshold, the separate runs, the clearing, the
  latest error naming the code, and the tie order
- [x] 1.3 The Thermomix Sensor names its four characteristics, and `AnyDriver` forwards the method —
  verify: a test checks that every characteristic of the connection script has a content and an
  unknown one has none; fixture tests on cut and damaged status frames give F1 and F2

## 2. The bindings and the gateway

- [x] 2.1 UniFFI: `FrameProblem`, `FrameProblemKind`, `FrameContent`, and
  `ProbeMonitor::frame_problem`, recorded before the error is returned — verify: a test feeds
  three cut status frames and reads "F1 · status · 3"; the Kotlin bindings' JVM tests pass
- [x] 2.2 The gateway records past its connection guard and publishes `incomplete_data` — verify:
  tests on the gateway cover the threshold, one publication for a lasting problem, the clearing,
  a frame outside a connection, and "none" before any frame
- [x] 2.3 The C ABI: `ROTISSEUR_CHANGED_INCOMPLETE_DATA`, the `incomplete_data` field, the header
  regenerated with `just c-header` — verify: an ABI test reads the entity through the C functions,
  and the size assertion holds
- [x] 2.4 The ESPHome component publishes the diagnostic text sensor `incomplete_data`, its row in
  `esphome/README.md` — verify: the component's key test and `just repository-check` pass

## 3. The app

- [x] 3.1 `CookMonitor` gives the frame problem in `MonitorState` and reports each rejected frame to
  a callback; `GattProbeLink` writes it with `Log.w` — verify: `:monitoring` tests on cut frames
  read the problem and the callback calls
- [x] 3.2 The chip under the state chip, and its sheet with the copy, in English and French, with
  "Code copied" on Android 12L and earlier — verify: screenshot tests of a cook with a problem, of
  the sheet and of "Code copied", in both themes and both languages; the app's unit tests and lint
  pass
- [x] 3.3 `docs/UX.md` (the zone, the sheet, the texts), `docs/PROBLEM-CODES.md`, `CONTEXT.md`, the
  README's status row and entity count, `docs/ROADMAP.md` (stage 3 item, stage 6 diagnostic
  screen, pending check), `AGENTS.md`'s reading table — verify: `just repository-check` passes

## 4. Integration

- [x] 4.1 The new reference screenshots, rendered by CI and fetched with `just ui-references <run
  id>` once looked at — verify: CI gate green on the pull request
- [x] 4.2 `just check` passes — verify: the command exits 0 locally

## Outside this change

- Stage 3 exit check (a complete real cook followed on a physical phone, with the notification
  and alerts): not a task of this change, which neither reaches nor moves it. It is tracked in
  `docs/ROADMAP.md`, stage 3, with the pending check that no frame problem shows on a phone that
  reads whole status frames.

## Workflow follow-up

- Archive the change once every task above is done: in the branch before the merge if they all
  are by then, otherwise in the pull request that does the last one.

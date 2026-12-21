# Tasks

## 1. App skeleton

- [x] 1.1 App module under `android/` on the toolchain of `design.md`, consuming the core
  through `android/core`, the Kotlin bindings of `add-core-bindings`, archived before this task
  starts; `just android-check` gains the app's build, unit tests and lint — verify:
  `just android-check` passes in CI
- [x] 1.2 `docs/UX.md`: voice, first run, empty and error states, themes — verify: maintainer review
- [x] 1.3 Compose theme from the `docs/UX.md` tokens, light and dark, with Sora and Lucide credited
  in `NOTICE`, and the screenshot-test tool — verify: screenshot tests of the theme's components in
  both themes, in English and French, and a test for the `cook-notification` scenario "Screenshot
  test" of "Readable figures"

## 2. Pairing

Starts once `add-pairing-contract` is archived.

- [x] 2.1 Module `android/pairing` on the JDK, and the drivers' discovery filters translated into
  the app's scan filters — verify: test for the `probe-pairing` scenario "Scan filters from the
  discovery filters"
- [x] 2.2 Pairing without screens, behind a temporary "Pair a probe" button: minSdk 31, permissions
  without location, filtered scan, companion-device association for the picked device on API
  31-32 and 33 and later, saved probes in DataStore, forgetting, start-up clean-up — verify: tests
  for every `probe-pairing` scenario, and the three hypotheses of `design.md` checked on a
  physical phone, their outcome recorded in `docs/UX.md`
- [x] 2.3 The probe listing in the core and the bindings, the address rule of the app through
  `addressKey`, and `:pairing` on the core's rules — verify: tests for every `probe-listing`
  scenario in `core/rotisseur/tests/`, for the `core-bindings` scenario "Same listing as the
  core", and the signal thresholds and the nearby window measured on a physical phone and recorded
  in `docs/research/`

## 3. Integration

- [x] 3.1 The rest of stage 3 split into one change per pull request: `add-android-pairing-wizard`,
  `add-android-probe-list`, `add-android-background-following`, `add-android-cook-notifications`
  and `add-android-release` — verify: `openspec validate --strict` passes on each
- [x] 3.2 `just check` passes — verify: CI gate green on the pull request
- [x] 3.3 Stage 3 exit check (a complete real cook followed on a physical phone, with the
  notification and alerts): not reachable from pairing alone; `add-android-release` owns it —
  verify: the pull request description says so

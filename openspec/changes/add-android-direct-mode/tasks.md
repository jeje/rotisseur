# Tasks

## 1. App skeleton

- [x] 1.1 App module under `android/` on the toolchain of `design.md`, consuming the core
  through `android/core`, the Kotlin bindings of `add-core-bindings`, archived before this task
  starts; `just android-check` gains the app's build, unit tests and lint — verify:
  `just android-check` passes in CI
- [x] 1.2 `docs/UX.md`: voice, first run, empty and error states, themes — verify: maintainer review
- [x] 1.3 Compose theme from the `docs/UX.md` tokens, light and dark, with Sora and Lucide credited
  in `NOTICE`, and the screenshot-test tool — verify: screenshot tests of the theme's components in
  both themes, in English and French

## 2. Pairing

Starts once `add-pairing-contract` is archived.

- [x] 2.1 Module `android/pairing` on the JDK, and the drivers' discovery filters translated into
  the app's scan filters — verify: test for the `probe-pairing` scenario "Scan filters from the
  discovery filters"
- [x] 2.2 Pairing without screens, behind a temporary "Pair a probe" button: minSdk 31, permissions
  without location, filtered scan, companion-device association for the picked device on API
  31-32 and 33 and later, saved probes in DataStore, forgetting, start-up clean-up — verify: tests
  for every `probe-pairing` scenario but the two of "First-run wizard", and the three
  hypotheses of `design.md` checked on a physical phone, their outcome recorded in `docs/UX.md`
- [ ] 2.3 Wizard, list of saved probes and their error states (A, B and D in `docs/UX.md`),
  navigation and view models, in English and French — verify: tests for the `probe-pairing`
  scenarios "Supported probes on the welcome screen" and "First launch with a charger nearby",
  and screenshot tests of each screen in both themes and both languages

## 3. Following a cook

- [ ] 3.1 Foreground service, background following, reconnection, slot explanation, docking —
  verify: tests for every `cook-following` scenario, replaying fixture sessions

## 4. Notification and alerts

- [ ] 4.1 Ongoing notification and Live Update — verify: tests and screenshot tests for every
  `cook-notification` scenario
- [ ] 4.2 Target reached, probe lost and cook ended alerts — verify: tests for every `cook-alerts`
  scenario on a deterministic clock

## 5. Release and exit

- [ ] 5.1 Signed sideload APK attached to a GitHub release, process in `docs/RELEASE.md` — verify:
  the APK installs over the previous one on a physical phone
- [ ] 5.2 Stage 3 exit check: a complete real cook followed on a physical phone, with the
  notification and the alerts, and `just check` passes

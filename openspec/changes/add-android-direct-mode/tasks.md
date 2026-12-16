# Tasks

## 1. App skeleton

- [ ] 1.1 `android/` module on the toolchain of `design.md`, consuming the core — verify:
  `just android-check` (build, unit tests, lint) passes in CI
- [ ] 1.2 `docs/UX.md`: voice, first run, empty and error states, themes — verify: maintainer review

## 2. Pairing

- [ ] 2.1 First-run wizard, filtered scan, companion-device association, saved probes — verify:
  tests for every `probe-pairing` scenario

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

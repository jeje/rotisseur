# Tasks

Starts once `add-android-direct-mode` is archived.

## 1. Wizard

- [ ] 1.1 The wizard's state machine in `:pairing`: steps, permissions, scan, Android's dialog,
  error states, and the first screen at start — verify: tests on the JDK for the `probe-pairing`
  scenarios "First launch with a charger nearby", "Scan that waits its turn" and "Last
  association removed outside the app"
- [ ] 1.2 Probe illustrations in `:ui`, recorded in `PROVENANCE.md`, and the disabled state of
  `PrimaryButton` — verify: screenshot tests in both themes
- [ ] 1.3 Screens A1 to A6 and their error states D1, D2, D2b and D9 (`docs/UX.md`), with their
  view models and navigation, in English and French; A2's title follows the number of cards it
  shows — verify: tests for the `probe-pairing` scenarios "Supported probes on the welcome
  screen", "Probe already saved", "Signal of a probe" and "Nothing picked yet", and screenshot
  tests of each screen in both themes and both languages, A5 also in landscape
- [ ] 1.4 The wizard on a physical phone, from a fresh install to a paired probe, and from the
  temporary button for a second probe — verify: the pull request records the run

## 2. Integration

- [ ] 2.1 `just check` passes — verify: CI gate green on the pull request
- [ ] 2.2 Stage 3 exit check (a complete real cook followed on a physical phone, with the
  notification and alerts): not reachable from the wizard alone; `add-android-release` owns it —
  verify: the pull request description says so

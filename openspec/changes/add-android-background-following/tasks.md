# Tasks

Starts once `add-cook-events` and `add-android-probe-list` are archived.

## 1. Core

- [ ] 1.1 The followed probe in `rotisseur-uniffi`, grouping a session, a link tracker, a cook
  progress and the cook events of `add-cook-events` — verify: test for the `core-bindings`
  scenario "Recorded cook through the bindings", and the Kotlin bindings' test on the JDK

## 2. Following

- [ ] 2.1 The following state on the JDK: frames, connections and time into the followed probe,
  reconnection, the slot explanation, docking — verify: tests for every `cook-following`
  scenario, replaying fixture sessions on a deterministic clock
- [ ] 2.2 Foreground service of type `connectedDevice`, the Bluetooth connection with `autoConnect`
  and its background start — verify: Robolectric tests of the service's start and stop, and the
  `cook-following` scenario "Phone locked during a cook" on a physical phone, recorded in the pull
  request
- [ ] 2.3 Cook screen C1 to C7, the B3 row and the states D5 to D8 (`docs/UX.md`), with their view
  models, in English and French; the signal thresholds of the cook screen settled in `docs/UX.md`
  — verify: screenshot tests of each screen and state in both themes and both languages

## 3. Integration

- [ ] 3.1 `just check` passes — verify: CI gate green on the pull request
- [ ] 3.2 Stage 3 exit check (a complete real cook followed on a physical phone, with the
  notification and alerts): the notification and alerts come with
  `add-android-cook-notifications`; `add-android-release` owns the check — verify: the pull
  request description says so

# Tasks

Builds on `add-cook-events`, archived, and on `add-android-probe-list`, whose branch it starts
from; that change is archived before this one merges.

## 1. Core

- [x] 1.1 The probe monitor in `rotisseur-uniffi`, grouping a session, a link tracker, a cook
  progress and the cook events of `add-cook-events` — verify: test for the `core-bindings`
  scenario "Recorded cook through the bindings", and the Kotlin bindings' test on the JDK

## 2. Monitoring

- [x] 2.1 The monitoring state on the JDK: frames, connections and time into the probe monitor,
  reconnection, the slot explanation, docking — verify: tests for every `cook-monitoring`
  scenario, replaying fixture sessions on a deterministic clock
- [x] 2.6 Bluetooth turned off during a cook: D1 on the cook screen, and the connection asked again
  once Bluetooth is back on — verify: tests of the cook screen's state and of the service, a
  screenshot test of D1, and the scenario "Bluetooth turned off during a cook" on a physical phone,
  recorded in the pull request
- [x] 2.7 A monitored probe asked for again, opened or its charger appearing, wakes its link
  instead of starting another — verify: a Robolectric test of the service, and the scenario
  "Monitored probe asked for again" on a physical phone, recorded in the pull request
- [ ] 2.2 Foreground service of type `connectedDevice`, the Bluetooth connection with `autoConnect`
  and its background start — verify: Robolectric tests of the service's start and stop, and the
  `cook-monitoring` scenario "Phone locked during a cook" on a physical phone, recorded in the pull
  request
  Open: its physical-phone part waits for the real cook grouped after the stack (this change,
  `add-android-cook-notifications`, `add-android-release`).
- [x] 2.4 The sticky service, with its monitored probes and "Got it" on disk, monitored again when
  the app's process starts or a watched charger appears — verify: Robolectric tests of the
  `cook-monitoring` scenarios "Process ended during a cook" and "Service not restarted by Android"
- [ ] 2.5 Monitoring started when a probe is taken out of its charger, through the companion-device
  presence, and "Follow automatically" in Settings — verify: tests of the probe chosen and of the
  setting, screenshot tests of Settings, and the scenario "Probe taken out of its charger" on a
  physical phone, recorded in the pull request
  Open: its physical-phone part waits for the real cook grouped after the stack (this change,
  `add-android-cook-notifications`, `add-android-release`).
- [x] 2.3 Cook screen C1 to C7, the B3 row and the states D1 and D5 to D8 (`docs/UX.md`), with the
  states they draw from, in English and French; the signal thresholds of the cook screen settled
  in `docs/UX.md` — verify: screenshot tests of each screen and state in both themes and both languages

- [x] 2.8 Monitoring ends after 30 minutes with nothing to monitor, and the core the cook started
  from is kept with the probe — verify: tests of the monitor on a deterministic clock, of the
  core's restore, and of the service across a restart
- [x] 2.9 The list's row after docking gives the latest of the docking and the charger's
  sightings — verify: a test of the rule
- [x] 2.10 A probe ended away from its charger is not monitored on its own again until back in
  it — verify: tests of the file kept and of the service's endings
- [x] 2.11 How the person is told that monitoring ended with nothing to monitor, once the form is
  chosen — verify: screenshot tests in both themes and both languages

## 3. Integration

- [x] 3.1 `just check` passes — verify: CI gate green on the pull request
  Done: CI gate green on [#23](https://github.com/jeje/rotisseur/pull/23), merged on 2026-12-23,
  checked by `gh`.
- [ ] 3.2 Stage 3 exit check (a complete real cook monitored on a physical phone, with the
  notification and alerts): the notification and alerts come with
  `add-android-cook-notifications`; `add-android-release` owns the check — verify: the pull
  request description says so
  Open: its physical-phone part waits for the real cook grouped after the stack (this change,
  `add-android-cook-notifications`, `add-android-release`).

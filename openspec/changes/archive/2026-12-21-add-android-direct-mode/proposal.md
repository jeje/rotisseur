# Proposal

## Why

The point of Rotisseur: follow a cook from a phone, without staying next to the oven or the
Thermomix. Roadmap stage 3 delivers the Android app reading the probe directly over Bluetooth.

This change lays the app's ground: the app and its theme, pairing a probe through the app's own
scan and the system dialog, and the rules every client follows to list probes, in the core. The
rest of stage 3 follows one change per pull request (see "Follow-up changes").

## What Changes

- The app module, its theme module `android/ui`, with screenshot tests, and `docs/UX.md`.
- Pairing without the wizard's screens, behind a temporary "Pair a probe" button. The app's own
  scan is filtered by the drivers' discovery filters and lists probes under their type's name; the
  system dialog then confirms the probe the person picked, alone. A probe is saved under its
  driver key, its address, and its address type when Android gives it (API 35 and later). No
  location permission.
- The rules every client follows to list probes, in the core's `listing` module: the
  address key, the numbered probe labels, the scan signal level and a saved probe's presence,
  nearby or last seen, inferred without connecting. The Android app takes them through the
  bindings.
- Tabular figures for temperatures and times, in the theme.

## Capabilities

### New Capabilities

- `probe-pairing`: finding, pairing, saving and forgetting probes.
- `probe-listing`: the rules every client follows to list probes: address key, probe labels, scan
  signal level and presence.
- `cook-notification`: how a cook in progress reads at a glance; this change brings its readable
  figures.

### Modified Capabilities

- `core-bindings`: the bindings give the core's probe listing, the presence on the wall clock the
  client passes.

Builds on `probe-model`, `probe-drivers` and `cook-progress` from `add-core-library`, on
the discovery filter and driver key of `add-pairing-contract`, and on `core-bindings` from
`add-core-bindings`, which gives Kotlin the core; both are archived before this change starts its
code.

## Follow-up changes

Each is one pull request, opened in `openspec/changes/`:

- `add-android-pairing-wizard`: the first-run wizard and its scan list.
- `add-android-probe-list`: the list of saved probes and their presence.
- `add-android-background-following`: a cook followed in the background, reconnection, the slot
  explanation and docking.
- `add-android-cook-notifications`: the ongoing notification, the Live Update and the alerts.
- `add-android-release`: the signed sideload APK, and the stage 3 exit check.

## Out of scope

- Everything the follow-up changes hold.
- Gateway mode (stage 4), the macOS app (stage 6), iOS.
- Setting a target from the phone: the target comes from the Thermomix.
- Google Play publication (stage 7).

## Impact

- New app module under `android/`, next to `android/core`, its theme module `android/ui`, and
  `android/pairing`, the pairing logic tested on the JDK; `just android-check`, already in
  `just check` and CI, grows to build, test and lint them.
- New `docs/UX.md`: voice, first run, empty and error states.
- New module `listing` in `rotisseur-core`, next to the scan rule, given to Kotlin by
  `rotisseur-uniffi`. `CONTEXT.md` and `docs/ARCHITECTURE.md` name it.

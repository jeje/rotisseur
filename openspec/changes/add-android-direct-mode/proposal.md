# Proposal

## Why

The point of Rotisseur: follow a cook from a phone, without staying next to the oven or the
Thermomix. Roadmap stage 3 delivers the Android app reading the probe directly over Bluetooth.

## What Changes

- First-run pairing wizard, then a list of saved probes. The app's own scan is filtered by the
  drivers' discovery filters and lists probes under their type's name; the system dialog then
  confirms the probe the person picked, alone. A probe is saved under its driver key, address
  and address type. No location permission.
- A cook followed in the background, with the Bluetooth link held by the app.
- An ongoing notification: core against target, remaining time, progress; promoted to a Live
  Update on Android versions that support it.
- Alerts: target reached, probe lost, cook ended.
- Explanations when the charger cannot take the phone (both of its slots in use).

## Capabilities

### New Capabilities

- `probe-pairing`: finding, pairing, saving and forgetting probes.
- `cook-following`: holding the link while a cook is followed, and recovering from losses.
- `cook-notification`: the ongoing notification of a cook in progress.
- `cook-alerts`: alerts that need someone's attention.

### Modified Capabilities

None. Builds on `probe-model`, `probe-drivers` and `cook-progress` from `add-core-library`, on
the discovery filter and driver key of `add-pairing-contract`, and on `core-bindings` from
`add-core-bindings`, which gives Kotlin the core; both are archived before this change starts its
code.

## Out of scope

- Gateway mode (stage 4), the macOS app (stage 6), iOS.
- Setting a target from the phone: the target comes from the Thermomix.
- Google Play publication (stage 7): the app ships as a signed APK on GitHub releases.

## Impact

- New app module under `android/`, next to `android/core`, its theme module `android/ui`, and
  `android/pairing`, the pairing logic tested on the JDK; `just android-check`, already in
  `just check` and CI, grows to build, test and lint them.
- New `docs/UX.md`: voice, first run, empty and error states.
- `docs/RELEASE.md`: sideload APK releases.

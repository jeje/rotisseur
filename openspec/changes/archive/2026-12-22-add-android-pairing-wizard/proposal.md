# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. `add-android-direct-mode` pairs a probe behind a
temporary "Pair a probe" button, without screens of its own. A person who opens the app for the
first time needs to be led: what the app does and which probes it supports, the two permissions,
the probes in reach, then Android's dialog.

## What Changes

- The first-run wizard of `docs/UX.md`, A1 to A6: welcome with the supported probes, permissions,
  the nearby probes, Android's dialog, paired, and the battery hint.
- Its error states: Bluetooth off (D1), Nearby devices refused (D2, D2b), nothing found (D9).
- The scan list gives each probe's signal level, none when the controller did not measure it; a
  probe already saved shows dimmed under its saved label and cannot be picked again; the way to
  continue shows from the start, disabled until a probe is picked.
- A scan that Android makes wait its turn says that the search is being prepared, and its time
  limit counts from the scan's start.
- A line drawing for each probe type, on the welcome screen.
- In English and French, in the light and dark themes.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `probe-pairing`: the first-run wizard and its scan list.

Builds on `probe-pairing`, `probe-listing` and the app of `add-android-direct-mode`, archived.

## Out of scope

- The list of saved probes (B in `docs/UX.md`): `add-android-probe-list`. Until it lands, the
  wizard ends on the app's current screen.
- Following a cook, its notification and alerts: `add-android-background-following` and
  `add-android-cook-notifications`.
- The signed APK and the stage 3 exit check: `add-android-release`.
- Releasing the associations Android keeps without a saved probe: a separate change.
- Gateway mode (stage 4).

## Impact

- `android/app`: the wizard's screens, their view models and the navigation into and out of the
  wizard; the temporary button leads to it.
- `android/ui`: the probe illustrations, recorded in its `PROVENANCE.md`, and a disabled state for
  the primary button.
- `android/pairing`: the wizard's state, tested on the JDK.
- `core/domain`, `core/uniffi`: `measured_rssi`, which tells a measured signal from the
  controllers' 127 dBm "not available", shared with the gateway and exposed to the app.
- `docs/UX.md` points to this change for the A screens.

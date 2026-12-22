# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. Once a probe is paired, the app opens on a
temporary screen. The person needs the list of their probes, whether each is in reach, a way to
forget one, and a way to pair another.

## What Changes

- The list of saved probes of `docs/UX.md`, B: each probe under its probe label, with its presence
  as the core infers it, nearby or last seen, without connecting.
- While the list shows, the app scans and updates the last-seen time of each saved probe it hears;
  it restarts that scan every 4 minutes, before Android slows it down.
- Forgetting from the list (B4), and the empty state (B1) once the last probe is forgotten.
- "Pair a probe" leads to the wizard; Settings shows the app version and the open-source licences.
- The temporary pairing screen goes.
- In English and French, in the light and dark themes.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `probe-pairing`: the list of saved probes and their presence.

Builds on `probe-pairing` and `probe-listing` of `add-android-direct-mode`, archived, and on the
wizard of `add-android-pairing-wizard`, which the list's "Pair a probe" opens.

## Out of scope

- A row's cook under way (B3) and the cook screen it opens (C): `add-android-background-following`.
- The docked row (D7): `add-android-background-following`.
- The signed APK and the stage 3 exit check: `add-android-release`.
- Gateway mode (stage 4).

## Impact

- `android/app`: the list, its row, the Forget sheet and Settings, with their view models; the
  temporary pairing screen and its button are removed.
- `android/pairing`: the list's state and the restart of its scan, tested on the JDK on a
  deterministic clock.
- `docs/UX.md` points to this change for the B screens and Settings.

# Design

## Context

See `proposal.md` for the motivation. The core from `add-core-library` decodes frames and
computes cook progress; this change lays the Android shell around it: the app, its theme, pairing,
and the listing rules in the core. Following a cook, its notification and alerts, the wizard's and
the list's screens and the release come in the follow-up changes the proposal names.

## Goals / Non-Goals

**Goals:**

- A probe paired once, through the system dialog, without the location permission.
- The rules for listing probes written once, in the core, for every client.
- The app's ground: its modules, theme, screenshot tests and toolchain.

**Non-Goals:**

- What the follow-up changes hold: the wizard's and the list's screens, background following,
  the notification and alerts, the release.
- Tablets and foldable-specific layouts beyond what Compose adapts on its own.
- A history of past cooks.

## Decisions

- **Pairing in two steps: the app's list, then the system dialog.** The app scans on its own,
  with the drivers' discovery filters translated into scan filters: one filter per rule, its name
  and its service required together, the filters combined by OR. It lists each device that the
  core's `claimant()` recognises under its type's name, taken from `drivers()`. The person picks
  one; the Companion Device Manager then receives that device's address alone, in a single device
  filter with `setSingleDevice(true)`, and its dialog only confirms it. The system dialog shows
  the name the device advertises and cannot tell two probes of the same type apart; the app's
  list can. No bonding. An associated device lets the app start its foreground service from the
  background when the probe appears.
- **Background start.** The app declares `REQUEST_COMPANION_RUN_IN_BACKGROUND`, which Android may
  grant with the association. The battery hint (A6 in `docs/UX.md`) comes with the wizard.
- **Permissions without location.** minSdk 31, so the Bluetooth scan takes `BLUETOOTH_SCAN`
  declared with `neverForLocation`: no location permission, and Location services need not be
  on. Android 10 and 11 required a location permission to scan, which is why they are left out.
  The app also asks for `BLUETOOTH_CONNECT`, and `POST_NOTIFICATIONS` on Android 13 and later,
  and declares `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_CONNECTED_DEVICE`. Once Android no
  longer shows a request, after two refusals, the app leads the person to its system settings.
- **Saved probes in DataStore.** A DataStore file in JSON, through kotlinx.serialization, is the
  source of truth. An entry holds the driver key, the address, the address type when Android gives
  it (API 35 and later; empty before), the association identifier, and the last-seen time on the
  wall clock, since it outlives the app's process. The identifier is empty on Android 12, where
  associations are known by address alone. Forgetting releases every association at the probe's
  address key, then removes the entry. At start, an entry without a matching system association
  is removed. The Companion Device Manager sits behind an interface,
  one implementation for Android 12 (API 31 and 32) and one for API 33 and later.
- **Probe listing in the core.** The rules every client follows to list probes live in a module
  of `rotisseur-core`, `listing`, `no_std` and allocation-free, so that the gateway and the Mac app
  inherit them: the address key (upper case), the probe labels, named from the registry (the
  type's name, or the key itself) and numbered, the scan signal level from a signal strength in
  dBm, and a saved probe's presence from its last-seen time and the current time. A module, not a
  crate: the labels need the registry, which only `rotisseur-core` holds, and the other three
  rules are a few lines that no other crate uses. `rotisseur-uniffi` gives the four to Kotlin,
  and `:pairing` calls them, `addressKey` staying its one entry point for addresses. The
  presence is the one rule of the core on the wall clock: a last-seen time is kept across
  processes and reboots, which a monotonic clock does not survive. The client passes both times;
  the core still reads no clock. A last-seen time later than now counts as away, so that a clock
  set back never shows a probe nearby. The states that need a connection (cooking, lost, on its
  charger) come with background following (`add-android-background-following`), from the link
  state.
- **Module `android/pairing`.** A JVM module, built like `android/core` and tested on the JDK
  against the host build of the core and the fixtures under `probes/`. It holds the translation
  of discovery rules into scan filter specifications, the sorting of scan results by `claimant()`
  and the numbering of a second probe of the same type, the saved-probe model and its DataStore
  serializer (`datastore-core` has no Android dependency), the start-up clean-up against an
  interface over the associations, and the permission route. The app keeps thin adapters over
  Android: the Bluetooth scanner and `ScanFilter.Builder`, the Companion Device Manager, DataStore
  on a file, the permission launchers. Their tests run on Robolectric at API 31 and at API 33 or
  later, with the driver lookup and the address key injected so that they never load the core's
  native library. `just android-check` gains `:pairing:test`.
- **Interface**: Jetpack Compose, light and dark themes following the system setting, one
  aubergine accent colour, a geometric typeface, tabular figures. The accent is not green: the
  app follows probes of several brands, and green means "good" in it. Details in `docs/UX.md`.
- **Theme module `android/ui`**: an Android library, without the core, holds the tokens, the
  typeface, the icons and the components. The app depends on it; screenshot tests run on it
  alone, so they never build the core for Android. Tokens are immutable, one set per theme,
  handed down through composition locals; Material is themed from them for system components
  only.
- **Screenshot tests**: Roborazzi on Robolectric, on the JDK, with no device or emulator.
  Captures run at API 36 until Robolectric renders API 37 without blank captures. Text
  antialiasing differs between macOS and Linux, so reference images are recorded on Linux in CI
  only, committed as PNG, and verified on every pull request. Tabular figures are also checked by
  measuring text widths, which does not depend on the platform.
- **Typeface and icons**: Sora's static Regular and SemiBold, as published upstream. Lucide's
  official SVGs from a release, with the stroke set to 1.8, turned into Compose vectors at build
  time by the Valkyrie Gradle plugin. Each enters with an entry in `NOTICE` and its licence in
  the theme's assets, which ship in the app for the settings screen to show. Sora has no narrow
  no-break space (U+202F), which French typography uses; that one character falls back to the
  system typeface.
- **Toolchain**, checked again when the stage starts: Gradle version catalog, Kotlin 2.5,
  Android Gradle Plugin 9.5, Compose BOM 2026.12, compileSdk 37.1 (which Compose 1.13 needs),
  minSdk 31, targetSdk 37, Android lint with every warning an error and no baseline. The core is
  built for one ABI for now, arm64-v8a, by cargo-ndk 4.1 against NDK r30.

## Risks / Trade-offs

- Three hypotheses, checked on a physical phone with task 2.2, before the wizard's screens:
  - [`neverForLocation` drops the charger from the scan results, as Android does for some
    beacons] → the permissions decision is reopened.
  - [`BLUETOOTH_SCAN` and `BLUETOOTH_CONNECT` come as two prompts rather than one, "Nearby
    devices"] → A2 asks them from the same screen either way; only its text changes.
  - [The association does not exempt the app from battery optimisation] → A6 shows, as planned.
- Two values of `probe-listing` were hypotheses, measured on a physical phone with a charger at
  0.5 m, at 3 m and behind a wall, the readings in `docs/research/2026-12-21-scan-signal.md`:
  - [The scan signal thresholds, good from -70 dBm and fair from -85 dBm, split the levels where
    the person does not expect them] → kept: 0.5 m and 3 m read good, behind a wall fair. Weak
    stays unmeasured, the weakest reading through one wall being -84 dBm.
  - [A probe that stays in reach goes more than 30 s without an advertisement the scan receives,
    and blinks between nearby and away] → kept at 30 s, a scan at full rate never going longer
    than 13.1 s; the gaps of a scan Android has slowed down led to the list scan's restart, in
    `add-android-probe-list`.

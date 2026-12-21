# Design

## Context

See `proposal.md` for the motivation. The core from `add-core-library` decodes frames and
computes cook progress; this change adds the Android shell around it. The charger accepts two
Bluetooth clients; with a Thermomix connected, one slot is left for the phone.

## Goals / Non-Goals

**Goals:**

- A cook followed reliably with the screen off, on recent Android versions.
- One notification that carries everything needed during a cook.

**Non-Goals:**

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
  grant with the association. The battery hint (A6 in `docs/UX.md`) stays, shown only when
  Android still reports the app as battery-optimised.
- **Permissions without location.** minSdk 31, so the Bluetooth scan takes `BLUETOOTH_SCAN`
  declared with `neverForLocation`: no location permission, and Location services need not be
  on. Android 10 and 11 required a location permission to scan, which is why they are left out.
  The app also asks for `BLUETOOTH_CONNECT`, and `POST_NOTIFICATIONS` on Android 13 and later,
  and declares `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_CONNECTED_DEVICE`. Once Android no
  longer shows a request, after two refusals, the app leads the person to its system settings.
- **Saved probes in DataStore.** A DataStore file in JSON, through kotlinx.serialization, is the
  source of truth. An entry holds the driver key, the address, the address type, the association
  identifier, and the last-seen time. The identifier is empty on Android 12, where associations
  are known by address alone. Forgetting calls `disassociate`, then removes the entry. At start,
  an entry without a matching system association is removed; when no entry remains, the wizard
  shows again. The Companion Device Manager sits behind an interface, one implementation for
  Android 12 (API 31 and 32) and one for API 33 and later.
- **Module `android/pairing`.** A JVM module, built like `android/core` and tested on the JDK
  against the host build of the core and the fixtures under `probes/`. It holds the translation
  of discovery rules into scan filter specifications, the sorting of scan results by `claimant()`
  and the numbering of a second probe of the same type, the saved-probe model and its DataStore
  serializer (`datastore-core` has no Android dependency), the start-up clean-up against an
  interface over the associations, and the permission route. The app keeps thin adapters over
  Android: the Bluetooth scanner and `ScanFilter.Builder`, the Companion Device Manager, DataStore
  on a file, the permission launchers. Their tests run on Robolectric at API 31 and at API 33 or
  later, with the driver lookup injected so that they never load the core's native library.
  `just android-check` gains `:pairing:test`.
- **Foreground service of type `connectedDevice`** holds the GATT link during a cook, and stops
  when following ends.
- **Live Update** through `Notification.ProgressStyle` with `setRequestPromotedOngoing(true)` and
  the `POST_PROMOTED_NOTIFICATIONS` permission (Android 16 and later); the same content with a
  classic ongoing notification elsewhere. The progress segment runs from the core at the start
  of cooking to the target.
- **Separate alert channel** with sound and vibration for target reached and probe lost; the
  ongoing notification stays silent.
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

- [Vendors kill background services] → foreground service, plus a battery-optimisation hint in
  the first-run wizard when the system reports the app as optimised.
- [The charger's second slot is taken] → the slot explanation, and the gateway (stage 4).
- [Promoted notifications differ between Android skins] → the classic notification carries the
  same content, and both are covered by screenshot tests.
- Three hypotheses, checked on a physical phone with task 2.2, before the screens of task 2.3:
  - [`neverForLocation` drops the charger from the scan results, as Android does for some
    beacons] → the permissions decision is reopened.
  - [`BLUETOOTH_SCAN` and `BLUETOOTH_CONNECT` come as two prompts rather than one, "Nearby
    devices"] → A2 asks them from the same screen either way; only its text changes.
  - [The association does not exempt the app from battery optimisation] → A6 shows, as planned.

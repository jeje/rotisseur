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

- **Companion Device Manager** for association: the system dialog replaces location-based
  Bluetooth permissions, and an associated device lets the app start its foreground service from
  the background when the probe appears. No bonding.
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
- **Toolchain**, checked again when the stage starts: Gradle version catalog, Kotlin 2.5,
  Android Gradle Plugin 9.5, Compose BOM 2026.12, compileSdk 37.1 (which Compose 1.13 needs),
  minSdk 29, targetSdk 37, Android lint with every warning an error and no baseline. The core is
  built for one ABI for now, arm64-v8a, by cargo-ndk 4.1 against NDK r30.

## Risks / Trade-offs

- [Vendors kill background services] → foreground service, plus a battery-optimisation hint in
  the first-run wizard when the system reports the app as optimised.
- [The charger's second slot is taken] → the slot explanation, and the gateway (stage 4).
- [Promoted notifications differ between Android skins] → the classic notification carries the
  same content, and both are covered by screenshot tests.

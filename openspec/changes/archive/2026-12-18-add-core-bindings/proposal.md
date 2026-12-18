# Proposal

## Why

Roadmap stage 3 (Android app v1, direct mode) puts the core behind a Kotlin app, and the first task
of `add-android-direct-mode` assumes a bridge between them without describing it. The core is
`no_std`, allocation-free and borrows static data; Kotlin needs owned values across a foreign
function interface. This change builds that bridge alone, checked on a computer against the
recorded fixtures, before any Android screen depends on it.

## What Changes

- A new crate, `rotisseur-uniffi` in `core/uniffi/`, exposes the core to Kotlin through UniFFI:
  the registered drivers as data (key, name, capabilities, discovery filter, connection script),
  the scan rule (`claimant`), and a probe session that takes frames and a monotonic timestamp
  and returns the snapshot.
- A new Kotlin/JVM module, `android/core`, carries the generated Kotlin bindings and runs the
  recorded fixtures through them, on a JDK alone, without the Android SDK.
- `just android-check` builds the library for the host, generates the bindings and runs the
  Kotlin tests; `just check` runs it, and CI runs it in its own job, only when the core, the
  fixtures or the Kotlin module change.
- The discovery types `Rule` and `Condition` become `DiscoveryRule` and `DiscoveryCondition` in
  the core, so that they do not clash with JUnit's `Rule` in Kotlin.
- Decision 0004 records where the bindings live and why, amending decision 0002, which put them
  behind a `uniffi` feature of the core.
- `deny.toml` accepts MPL-2.0 for the UniFFI crates only.

## Capabilities

### New Capabilities

- `core-bindings`: how a client in another language reaches the core: the drivers as data, the
  scan rule and probe sessions, with the same results as the core itself on every fixture.

### Modified Capabilities

None. The renamed discovery types keep every requirement of `probe-drivers`.

## Out of scope

- The Android app itself: the Android library build (cargo-ndk, ABIs, NDK), the `:app` module and
  its CI job come with the Android skeleton, the next step of stage 3.
- Running the connection script against a real Bluetooth link: the GATT runner comes with
  background following (`cook-following`).
- Cook progress (`RemainingTime`) across the bindings: added with the notification that shows it.
- The C ABI for the gateway (stage 4) and Swift bindings (stage 6).
- Licence texts shipped in the APK: added with the release step of stage 3.

## Impact

- New crate `core/uniffi/`, a workspace member; the RISC-V build of `rotisseur-core` stays
  `no_std` and unchanged.
- New Gradle build under `android/` with one JVM module; Gradle, a JDK and the build's version
  catalog enter `mise.toml` and the repository.
- `core/driver`, the Thermomix Sensor driver and their tests: discovery types renamed.
- `core/model/tests/architecture.rs`: `rotisseur-uniffi` may reach the drivers, through
  `rotisseur-core` only.
- `core/deny.toml`, `justfile`, `.github/workflows/ci.yml`, `docs/ARCHITECTURE.md`,
  `docs/RUST.md` (unsafe code exceptions), `docs/decisions/0004-*.md`.
- `add-android-direct-mode`: task 1.1 points to this change.

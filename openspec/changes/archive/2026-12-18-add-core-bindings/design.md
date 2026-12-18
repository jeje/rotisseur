# Design

## Context

See `proposal.md` for why. The core's public API is shaped for `no_std` firmware, which a foreign
function interface cannot carry as it is:

- the drivers are a static registry (`rotisseur_core::DRIVERS`) of `AnyDriver` values, whose
  discovery filters and connection scripts are `&'static` slices;
- an `Advertisement` borrows its name, services and manufacturer data from the caller;
- `Session::on_frame` takes `&mut self`, and `snapshot()` returns a borrowed `&Snapshot` whose
  `Channels` keeps its fields private;
- a `Timestamp` is milliseconds on a clock the caller chooses;
- the workspace forbids `unsafe_code`, warns on every `std` path that `core` offers, and builds
  `rotisseur-core` for `riscv32imc-unknown-none-elf` in `just core-test`.

The Android app is the first client. Its Bluetooth code will be Kotlin; the core stays the only
place where frames are decoded.

## Goals / Non-Goals

**Goals:**

- One crate holds every type and function a foreign client sees, so the core keeps no FFI code
  and no `std`.
- The bindings are checked without a phone: Rust tests compare them with the core on every
  fixture, and Kotlin tests run the generated bindings on a JDK.
- The Android build of later steps reuses this crate and this Gradle build unchanged.

**Non-Goals:**

- A stable API for clients outside this repository: the bindings change with the app.
- Asynchronous functions or callbacks across the interface: the client calls, the core answers.
- Performance work: a frame arrives about once a second.

## Decisions

### 1. A separate crate, `rotisseur-uniffi`, rather than a `uniffi` feature of the core

The crate lives in `core/uniffi/`, depends on `rotisseur-core` and `uniffi`, uses `std`, and
builds as `cdylib` (for the client) and `lib` (for its Rust tests).

Why:

- Owned mirror types are needed in any case, since UniFFI cannot carry borrowed or `'static`
  slices. A feature flag would put them, and their `std`, behind `cfg` in a `no_std` crate.
- The MPL-2.0 dependencies and the standard library stay out of the firmware's graph.
- Swift bindings (stage 6) reuse the same crate; the C ABI (stage 4) stays a separate crate.

Alternatives: exporting from `rotisseur-core` behind a `uniffi` feature, as decision 0002 put
it (rejected for the reasons above); a hand-written JNI layer (rejected: `unsafe` by hand, and
Swift would need a second one). Decision 0004 records this and amends 0002.

### 2. A small, owned surface

The crate exports:

- `drivers() -> Vec<DriverInfo>`: key, name, capabilities, discovery filter and connection
  script of each registered driver, in the registry's order;
- `claimant(advertisement: Advertisement) -> Option<String>`: the key of the driver that claims
  it, with the core's rule;
- `ProbeSession`, an object: `new(driver_key)`, `on_frame(characteristic, value, at_millis)`,
  `on_disconnected(at_millis)`, `snapshot()`.

Every other exported type mirrors a core type field for field, as an owned record or enum:
`Advertisement`, `ManufacturerData`, `DiscoveryFilter`, `DiscoveryRule`, `DiscoveryCondition`,
`GattOperation`, `CharacteristicId`, `Capability`, `Snapshot`, `Channel`, `ChannelKind`,
`CookStatus`, `CookState`, `Disconnection`. `From` conversions do the copying, so a field added
to the core fails to compile here until it is mirrored.

Errors: `BindingError::UnknownDriver { key }` from the constructor, and a mirrored `FrameError`
from `on_frame`. Kotlin receives both as exceptions; UniFFI turns a panic into an internal
exception rather than a crash.

Alternatives: exposing the `Driver` and `Session` traits as foreign traits (rejected: clients
need data, not dispatch); serialising snapshots to JSON across the boundary (rejected: an untyped
format the client parses again).

### 3. `Uuid` crosses as text, `java.util.UUID` in Kotlin

`Uuid` is a UniFFI custom type lowered to its lowercase hyphenated string. `uniffi.toml` maps
it to `java.util.UUID`, which Android's Bluetooth API takes. Alternative: 16 bytes (rejected:
the Kotlin side would rebuild a `UUID` from two longs by hand).

### 4. The client gives the time

`on_frame` and `on_disconnected` take `at_millis: u64` (`ULong` in Kotlin), which becomes the
core's `Timestamp`. Android passes `SystemClock.elapsedRealtime()`, which keeps counting in deep
sleep, as the spec requires. The crate reads no clock, so tests replay fixtures at their recorded
times (`rotisseur_testkit::at_seconds`). Alternative: reading `Instant::now()` in the crate
(rejected: untestable, and `Instant` stops during sleep on Android).

### 5. A session behind a mutex

UniFFI objects are shared (`Arc`) and their methods take `&self`, so `ProbeSession` holds a
`std::sync::Mutex<AnySession>`. Calls on one session are serialised; a poisoned lock is
recovered with `PoisonError::into_inner`, since the session holds plain data. Alternative: a
lock-free cell (rejected: nothing to gain at one frame a second).

### 6. Names Kotlin can use as they are

`Rule` and `Condition` become `DiscoveryRule` and `DiscoveryCondition` in the core itself, so
there is one name per concept: `Rule` collides with JUnit's `@Rule`, and `Condition` with
`java.util.concurrent.locks.Condition`. `Channel` (kotlinx.coroutines) and `Snapshot` (Compose)
keep their glossary names: a Kotlin file that needs both imports one under an alias. No
requirement of `probe-drivers` changes.

### 7. A host build for the bindings, driven by Gradle

- `rotisseur-uniffi` carries an `uniffi-bindgen` binary, behind a `bindgen` feature that only
  the generator turns on, so the generator always matches the library's UniFFI version.
- `android/` holds a Gradle build (wrapper, version catalog, settings) with one module,
  `android/core`: Kotlin/JVM, JNA as a plain jar, JUnit tests.
- Gradle tasks run `cargo build -p rotisseur-uniffi` for the host, then
  `uniffi-bindgen generate --library` on the built library, into `build/generated/`. Generated
  sources are never committed. Tests find the library through `jna.library.path`.
- The JDK is pinned in `mise.toml`; Gradle through its wrapper, with its distribution checksum.

The next step adds the Android library build (cargo-ndk) and the `:app` module to the same build;
`android/core` becomes an Android library then, or stays JVM and is fed by it.

Alternatives: Gobley's Gradle plugins (rejected for now: they choose the cargo invocation and
target layout, which the Android step needs to control; to reconsider then);
rust-android-gradle (unmaintained); committing generated bindings (rejected: they drift from the
library).

### 8. `just check` runs everything; CI runs it in two jobs

- New recipe `android-check`: `./gradlew :core:test` under `android/`.
- `just check` runs the current recipes and `android-check`. Contributors run one command.
- CI splits it: the `repository` job runs everything but `android-check`, and a new `android`
  job runs `android-check` with its JDK and Gradle caches. The `android` job runs on pull
  requests only when they change `core/`, `probes/`, `android/`, the workflow, or `mise.toml` and
  the `justfile`, which pin its JDK and define its recipe; on `main` and manual runs, always. A
  `changes` job finds the changed paths. The CI gate already counts a skipped job as passed, and
  gains `changes` and `android` in its `needs`: a failed `changes` job skips `android`, and must
  still fail the gate.
- Both jobs use GitHub's own actions and mise's only, as the repository allows
  (`docs/decisions/0001-repository-practices.md`): `changes` compares the pull request's merge
  commit with the base branch through `git diff`, `actions/cache` keeps Gradle's files, and a step
  checks the wrapper jar against the checksum Gradle publishes for its version.

Alternative: a single job that always runs Gradle (rejected: every documentation pull request
would pay for a JDK and a Gradle start).

### 9. Licences

UniFFI is MPL-2.0. `core/deny.toml` gains exceptions for the `uniffi*` crates only, not a global
allowance; MPL-2.0 applies per file and leaves Rotisseur's own code under its licence. The
generator also brings `target-lexicon` (Apache-2.0 with the LLVM exception, which only loosens
Apache-2.0), an exception for that crate alone. Shipping the licence texts in the APK comes with
the release step.

### 10. Which UUID a fixture frame came from

Fixtures name characteristics (`EstimatorCookStatus`).

- The Rust parity tests use the driver's `characteristic::named`, as the core's tests do.
- The Kotlin test keeps a small name → UUID table. It checks the table itself: every name used
  by `expected.json` is in it, and every UUID in it appears in the driver's connection script as
  the bindings return it.

Alternative: adding names to the driver contract (rejected for now: only fixtures need them).

### 11. The architecture test

`core/model/tests/architecture.rs` lets `rotisseur-uniffi` depend on drivers through
`rotisseur-core` only: its direct dependencies name no driver crate. This is the "Dependencies of
the bindings" scenario.

## Risks / Trade-offs

- [UniFFI's generated scaffolding contains `unsafe` (exported `extern "C"` functions), which the
  workspace forbids] → checked while building the crate: rustc does not lint `unsafe_code` in code
  expanded from another crate's macros, so `rotisseur-uniffi` keeps the workspace's lints,
  `forbid` included, and an `unsafe` written in the crate itself is still refused. `docs/RUST.md`
  says so; the C ABI crate stays the only exception.
- [Generated code trips pedantic lints] → crate-level `#[expect(lint, reason)]` for those lints
  only, so they go stale when UniFFI fixes them.
- [A dependency of UniFFI's generator carries a licence outside `deny.toml`] → `cargo deny`
  fails; add that licence only with its reason, or scope it to that crate.
- [JNA cannot load the host library on a CI runner or a contributor's Mac] → the build passes
  `jna.library.path` explicitly; the `android` job runs on Linux, contributors on macOS, both
  covered by `cargo build` for the host.
- [UniFFI breaks its API between minor versions] → pinned exactly in `Cargo.toml`; Dependabot
  updates the library and the generator together, since they are one crate.
- [Mirror types drift from the core] → `From` conversions are exhaustive, and the parity tests
  compare every snapshot after every frame.

## Open Questions

- Whether the Android step keeps `android/core` as a JVM module fed by the app, or turns it into
  an Android library. Either keeps this change's tests.
- Whether the charger's characteristic names belong in the driver contract, once a second probe
  shows how other drivers name theirs.

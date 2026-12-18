# Tasks

## 1. Discovery names

- [x] 1.1 Rename `Rule` and `Condition` to `DiscoveryRule` and `DiscoveryCondition` in
  `core/driver`, the Thermomix Sensor driver and the core's tests — verify: `just core-test`
  passes, and no Rust file under `core/` names `Rule` or `Condition` alone

## 2. Bindings crate

- [x] 2.1 Create `core/uniffi/` (`rotisseur-uniffi`, workspace member, `cdylib` and `lib`,
  UniFFI pinned exactly, the workspace's lints with `unsafe_code` still forbidden, the
  `uniffi-bindgen` binary behind a `bindgen` feature); add the MPL-2.0 exceptions for the
  `uniffi*` crates, and the generator's `target-lexicon`, to `core/deny.toml`; say in
  `docs/RUST.md` why the crate needs no `unsafe` exception — verify: `just core-test` passes,
  including `cargo deny` and the RISC-V build of `rotisseur-core`
- [x] 2.2 Let `rotisseur-uniffi` reach drivers through `rotisseur-core` only, in
  `core/model/tests/architecture.rs` — verify: the test passes for "Dependencies of the bindings",
  and fails when the crate names the Sensor driver directly
- [x] 2.3 Drivers as data and the scan rule: owned mirror types with `From` conversions, `Uuid`
  as a text custom type, `drivers()` and `claimant()` — verify: Rust tests for "Same drivers as
  the core", "Every recorded advertisement" and "Operations a client can be asked to perform"
- [x] 2.4 `ProbeSession` behind a mutex, with `BindingError::UnknownDriver` and the mirrored
  `FrameError` — verify: Rust tests for "Session from the scan", "Unknown driver key", "Every
  recorded frame", "Damaged frame", "Replay at recorded times" and "Every recorded disconnection"
- [x] 2.5 Decision 0004 (where the bindings live, amending 0002), and the crate in the table of
  `docs/ARCHITECTURE.md` — verify: decision 0002 links to 0004, and `just check-links` passes

## 3. Kotlin module

- [x] 3.1 Gradle build under `android/`: wrapper with its distribution checksum, version
  catalog, settings, and the `android/core` Kotlin/JVM module with JNA and JUnit; the JDK pinned
  in `mise.toml`; Gradle tasks that build the host library and generate the bindings into
  `build/generated/`, with `uniffi.toml` mapping `Uuid` to `java.util.UUID` — verify: after
  `just setup` on a clean clone, `./gradlew :core:compileKotlin` succeeds under `android/`, and
  `git status` shows no generated file
- [x] 3.2 Kotlin tests: the key frames of `expected.json`, the self-checking table of
  characteristic names, and an unknown driver key — verify: `./gradlew :core:test` runs "Key
  frames from a client test" and "Unknown driver key" and passes
- [x] 3.3 `just android-check`, run by `just check`; `AGENTS.md` (stack table, Verify) and
  `justfile` comments say how the checks split between the two CI jobs — verify: `just check`
  passes locally

## 4. CI

- [x] 4.1 `android` job: JDK and Gradle caches, `just android-check`, run on pull requests that
  change `core/`, `probes/`, `android/` or the workflow, always on `main` and manual runs; the
  `repository` job runs every other recipe; the CI gate needs both — verify: `just lint-actions`
  passes, and on this pull request both jobs run and the CI gate is green

## 5. Integration

- [x] 5.1 Point task 1.1 of `add-android-direct-mode` to this change — verify:
  `just spec-validate` passes
- [x] 5.2 `just check` passes — verify: CI gate green on the pull request
- [x] 5.3 Stage 3 exit check: not reachable from the bindings alone; `add-android-direct-mode`
  builds on this change and owns it — verify: its proposal and tasks name this change as a
  prerequisite

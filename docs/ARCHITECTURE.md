# Architecture

How the code of Rotisseur fits together. Why it is built this way:
[`decisions/0002-core-technology.md`](decisions/0002-core-technology.md), and for the bindings
[`decisions/0004-core-bindings.md`](decisions/0004-core-bindings.md).

## The shared core

One Rust workspace in `core/` holds everything that must give the same values on every client:
decoding the probes, turning estimates into a displayed time, telling whether the probe is
heard, and naming and describing the probes a client lists. The Android app reaches it through
UniFFI and `rotisseur-uniffi` (stage 3), the ESPHome gateway through a C library prebuilt per chip
family (stage 4).

```mermaid
flowchart BT
  domain["rotisseur-domain<br/>model, driver contract, link state,<br/>signal, cook progress, cook events"]
  thermomix["rotisseur-thermomix-sensor<br/>a driver"]
  tp904["rotisseur-thermopro-tp904<br/>a driver"]
  core["rotisseur-core<br/>every driver and the probe listing, for clients"]
  uniffi["rotisseur-uniffi<br/>the core for Kotlin"]
  cabi["rotisseur-c<br/>the core for firmware, in C"]
  testkit["rotisseur-testkit<br/>recorded fixtures, for tests"]

  thermomix --> domain
  tp904 --> domain
  core --> domain
  core --> thermomix
  core --> tp904
  uniffi --> core
  cabi --> core
  testkit --> domain
```

| Crate | Path | Holds |
| --- | --- | --- |
| `rotisseur-domain` | `core/domain/` | Everything below the drivers, one module each. `model`: brand-free description of a probe, a snapshot of its channels, cook status, battery, signal and docking, and its capabilities. `driver`: the contract every driver fulfils, a key that never changes, a discovery filter given as data, connection script, silence threshold, a short name for a narrow screen, sessions that turn frames into a snapshot. `link`: whether a probe is heard, across connections, and why not when it is not: waiting, connected, silent, lost or docked, with the time it was last heard. `signal`: whether a signal strength a Bluetooth controller reports was measured, 127 being its "not available". `cook_progress`: what a person sees of the remaining time, estimating, about N min, a smoothed countdown, done. `cook_events`: when a cook calls for attention, decided once for every client, target reached, probe lost and found, cook ended with its summary |
| `rotisseur-thermomix-sensor` | `core/drivers/thermomix-sensor/` | Thermomix Sensor driver, following [`PROTOCOL.md`](PROTOCOL.md) |
| `rotisseur-thermopro-tp904` | `core/drivers/thermopro-tp904/` | ThermoPro TP904 driver, following its [probe README](../probes/thermopro-tp904/README.md): the login written on connection, the readings of its two wired probes |
| `rotisseur-core` | `core/rotisseur/` | Every driver behind one type, the scan rule, the probe listing (the address key, the probe labels and their short labels, a scan's signal level, whether a saved probe is nearby), the raw frame log's lines, the domain's modules re-exported under the same names, and the entry point of the bindings |
| `rotisseur-uniffi` | `core/uniffi/` | The core for clients in other languages, through UniFFI: drivers as data, the scan rule, probe sessions, the probe listing, the frame log, as owned types |
| `rotisseur-c` | `core/c/` | The core for firmware written in C or C++, the ESPHome gateway first: a gateway in caller-owned storage, its functions and their types, built as a static library whose header cbindgen writes |
| `rotisseur-testkit` | `core/testkit/` | Test support: reads `probes/<probe>/fixtures/` |

## Crates: module first

New code in `core/` goes into a module of the crate that uses it. A new crate is added only for a
boundary that Cargo or the architecture test (`core/domain/tests/architecture.rs`) checks, and its
proposal names that boundary. The test lists every crate with its boundary and fails on any crate
it does not list, so adding one means adding its row here and in the test. Why:
[`decisions/0005-module-first.md`](decisions/0005-module-first.md).

A shared rule that needs no driver goes into a module of `rotisseur-domain`; one that needs the
registry goes into `rotisseur-core`, as `listing` does.

| Crate | Boundary | Checked by |
| --- | --- | --- |
| `rotisseur-domain` | Below every driver: depends on no crate of the workspace | Cargo, since a driver depends on it and the reverse would be a cycle; the architecture test |
| A driver, under `core/drivers/` | One crate per probe: depends on `rotisseur-domain` only | Cargo, since `rotisseur-core` depends on it; the architecture test, for another driver |
| `rotisseur-core` | The one shipped crate that knows every driver; no standard library | The architecture test; the RISC-V build of `just core-test` |
| `rotisseur-uniffi` | The standard library and UniFFI, under the MPL, kept apart; reaches the drivers through `rotisseur-core` only | The architecture test: it depends on `rotisseur-core` and on no driver, and no other crate uses UniFFI |
| `rotisseur-c` | The one crate with `unsafe` code, at the C boundary; no standard library, no heap; reaches the drivers through `rotisseur-core` only | The architecture test: it depends on `rotisseur-core` and on no driver, and it alone relaxes `unsafe_code`; the RISC-V build of `just core-test`, whose library exports `rotisseur_*` symbols only |
| `rotisseur-testkit` | The standard library and `serde_json`, for tests only | The architecture test: no crate has it as a normal or build dependency |

The fixture tests of `rotisseur-domain` drive the real drivers through dev-dependencies, which
depend on `rotisseur-domain` in turn. Cargo allows it for tests in `tests/`, which see one copy of
the domain. A `#[cfg(test)]` module in `src/` would see two, and its types would not match: fixture
tests stay in `tests/`.

## Rules

- **No driver below the registry.** Only `rotisseur-core` depends on drivers,
  `rotisseur-testkit` and dev-dependencies excepted. The architecture test
  (`core/domain/tests/architecture.rs`) fails otherwise: adding a probe never changes the model,
  the contract, the cook progress rules, the link state or the cook events.
- **No standard library, no heap.** Every crate but the test kit and the bindings runs on an
  ESP32 unchanged: `just core-test` builds `rotisseur-core` for a RISC-V microcontroller to prove
  it.
- **No clock of its own.** Every function takes the time it runs at, so tests drive a
  deterministic clock. Clients pass a monotonic clock, never the wall clock, which can be set
  during a cook; they turn a time into a time of day only to show it. One exception: the
  presence of a saved probe (`rotisseur-core`'s `listing`) takes wall-clock times, since its
  last-seen time outlives the app's process; a last-seen time later than the current time counts
  as away.
- **Read-only towards probes.** A connection script holds reads and subscriptions only: the
  contract can express neither a write nor bonding. A probe that requires a write brings it into
  the contract, with the section of `PROTOCOL.md` that documents it.
- **Tests at contract boundaries**: a session fed with recorded frames, the cook progress fed
  with statuses, the link state with snapshots, and the cook events with snapshots and the link,
  on a test clock. One test per spec scenario, named after it.
- **Rust rules** in [`RUST.md`](RUST.md): established crates before code written by hand, typed
  errors, no panic in library code. Its dependencies and why: [`decisions/0003-rust-dependencies.md`](decisions/0003-rust-dependencies.md).

## Adding a probe

1. Document its protocol and add reviewed fixtures under `probes/<probe>/fixtures/`, including
   its recorded advertisement with each packet apart. The Mac bench merges them: what a passive
   scanner misses travels in the scan response, as the
   [advertising log](research/2026-12-17-advertising.md) measured.
2. Add a crate under `core/drivers/<probe>/` that implements `Driver`, which opens its
   `Session`, and `Session`. Its service and characteristic UUIDs are constants written with
   `uuid!`, re-exported by `rotisseur-domain`.
3. In `core/rotisseur/src/lib.rs`, add a variant to `AnyDriver` and `AnySession`, and list it in
   `DRIVERS`. Its key is the name of its folder under `probes/`. In
   `core/rotisseur/tests/probe_drivers.rs`, add the key to `KEYS`: the tests then expect the
   driver to claim, from the advertising packet alone, every advertisement recorded under its
   folder, and no other. A key is never removed: a removed driver's key moves to
   `RETIRED`, which no driver takes again. `probe_without_a_driver_ignored` checks each
   recorded probe against the other drivers, as a probe whose driver is absent, and every driver
   against any probe folder that has none.
4. Name its characteristics in `Driver::characteristic_names`, with the names its protocol
   document and its recordings give them: the tests look a fixture's characteristic up there, and
   the frame log names it there. Through the bindings, a Kotlin test under
   `android/core/src/test/` opens a session from its recorded advertisement and decodes its key
   frames.

The second probe, the ThermoPro TP904, leaves for a change of its own (task 5.2 of
`add-thermopro-tp904-driver`) what the core's design left for when there are two
([`design.md`](../openspec/changes/archive/2026-12-17-add-core-library/design.md), sections
"Drivers behind one type" and "Risks / Trade-offs"):

- a `macro_rules!` that lists each driver once generates `AnyDriver`, `AnySession` and `DRIVERS`,
  in place of step 3;
- the test helpers that depend only on the contract move to `rotisseur-testkit`;
- the `probe-drivers` tests take a table that gives each probe its own fixtures, and the cook
  progress replay goes through the test kit.

## Checks

```bash
just core-test   # format, lints, tests on every fixture, docs, dependency licences and
                 # sources, build without the standard library
```

`just check` runs it too, locally and in CI.

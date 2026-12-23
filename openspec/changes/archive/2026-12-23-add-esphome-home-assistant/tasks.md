# Tasks

Started once the maintainer had answered the decisions in `design.md`, on 22 December.

## 1. The gateway's rules in the core

- [x] 1.1 `gateway` module of `rotisseur-core`: the monitored device from passive scans or a
  configured address, the driver's connection steps, reconnection on the next advertising
  packet, the silent connection dropped, the link state kept across connections — verify: tests
  on a deterministic clock for every `gateway-component` scenario except coexistence and the
  example audit
- [x] 1.2 The entity values: decoded temperatures, target, cook state, link state, and remaining
  time in whole minutes rounded up, unknown when the core has none — verify: tests for every
  `gateway-home-assistant` scenario but the names, and the fixture suite through the module

## 2. C ABI

- [x] 2.1 `rotisseur-c` crate under `core/c/`, `no_std` without a heap, over the `gateway`
  module; its row in `docs/ARCHITECTURE.md`; the architecture test allows `unsafe` there alone
  — verify: `just core-test`, including tests at the C boundary for the fixture suite
- [x] 2.2 cbindgen pinned in `mise.toml`, the header committed, storage size and alignment
  exported — verify: `just core-test` fails when the header is out of date
- [x] 2.3 Build for `xtensa-esp32-none-elf` into the component folder, ignored by git — verify:
  `just esphome-build` produces the library, and an `nm` check finds only `rotisseur_*` symbols
  exported

## 3. ESPHome component

- [x] 3.1 `esphome/components/rotisseur/`: the Thermomix Sensor platform schema, the library
  linked through `esp32.add_src_cmake`, the `BLEClientBase` and scanner glue, the sensors and text
  sensors — verify: the example compiles, and `static_assert` checks the storage against the
  header
- [x] 3.2 `esphome/example.yaml`, the blocks to add to an existing device: the component,
  `max_connections: 4` beside the Bluetooth proxy, the probe and the `debug` heap sensors, the
  blocks to merge marked — verify: `just esphome-check` compiles them after a stand-in device for
  the M5Stack Atom Lite, validates the probe-address cases, and the secret scan finds nothing
- [x] 3.3 `esphome/README.md`: adding the blocks to an existing device and merging the ones it
  has, the connection budget, the charger's two clients, entity names and identifiers, the ESPHome
  version — verify: a test
  compares the README's entity table with the platform schema

## 4. Tooling and roadmap

- [x] 4.1 ESPHome 2026.12.2 and Espressif's Rust toolchain pinned in `mise.toml`, 2026.12.0 the
  declared minimum, `just esphome-check` called by `just check`, the `esphome` CI job required by
  CI gate — verify: the job runs green on the pull request and is skipped when its paths are
  unchanged
- [x] 4.2 `docs/ROADMAP.md` stage 4 split into steps 4a to 4e — verify: `just repository-check`

## 5. Exit

- [x] 5.1 `just check` passes — verify: CI gate green on the pull request
- [ ] 5.2 Step 4a exit check: a real cook monitored in Home Assistant through one of the
  maintainer's M5Stack Atom Lite Bluetooth proxies, updated over the air after the maintainer's
  go-ahead, with its free memory measured before and during the cook, then its own configuration
  flashed back — verify: the pull request records the run
  Open: 5.2 needs a real cook; it is grouped with the Android app's real-cook trials (#24,
  `add-android-cook-notifications`).
  Done so far, without a cook: two over-the-air trials on a real proxy (2026-12-23), each with
  the probe connected and its values read in Home Assistant, the free memory measured, and the
  proxy's own configuration flashed back; the pull request records both.

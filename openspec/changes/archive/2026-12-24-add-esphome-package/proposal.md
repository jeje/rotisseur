# Proposal

## Why

Roadmap stage 4b, the second step of the gateway. After 4a, adding the gateway to a device means
building the Rust core for its chip with Espressif's toolchain, then copying the example's blocks
into the device's configuration: few people who run a Bluetooth proxy have that toolchain, and
the blocks drift from the component as it changes. The component runs on the classic ESP32 only,
while many proxies now run on an ESP32-S3 or a RISC-V ESP32-C3 or C6.

This step makes the gateway something a configuration imports: a few lines, pinned to a tag
that carries the core already built for each chip, with the licence texts of the crates it links.

## What Changes

- A package, `esphome/rotisseur.yaml`, that an existing device configuration imports with
  `packages:`, pinned to a release tag. It brings the component from that same tag, the
  Bluetooth client it needs and the Thermomix Sensor's entities, and leaves the device's own
  blocks, its Bluetooth proxy among them, as they are.
- Remote packages cannot look up secrets, so the package takes substitutions instead: the probe's
  address, which the local configuration sets from its own `secrets.yaml`, and the component's
  source, which a release sets to its own tag.
- An empty address names no device, so that the package's default monitors the device the core
  claims, as a probe without an address does today.
- The core prebuilt for each supported chip: the classic ESP32 and the ESP32-S3 (Xtensa), the
  ESP32-C3 and ESP32-C6 (RISC-V). The component picks the one for the device's chip and refuses
  a chip it has no build for.
- A release workflow: after each merge that changes the gateway, it builds the core for each
  chip, then tags a release commit that adds the builds and points the package at its tag, and
  publishes a GitHub release with the builds, their checksums and the licence texts attached.
- The licence texts of the crates the core links into the firmware, gathered next to the builds
  at the tag, and checked against `cargo tree` (decision 0003).
- CI compiles the example and the package for each supported chip.

## Capabilities

### New Capabilities

- `gateway-package`: how a device gets the gateway: the package and its substitutions, the
  release tag carrying the core prebuilt per chip, and the licence texts that come with it.

### Modified Capabilities

- `gateway-component`: "Configured address" takes an empty address as no address; a new
  requirement names the supported chips, and "Coexistence with a Bluetooth proxy" is checked on
  each of them.

## Out of scope

- MQTT: stage 4c. The web server event stream: stage 4d. The app's gateway mode and the stage 4
  exit check: stage 4e.
- Flashing a board, over the air or by cable: the builds are compiled and checked, and the tries
  on a real board wait for the maintainer, as a pending check.
- Several probes from the package: it declares one; a device with two probes keeps the
  example's blocks, or extends the package's list.
- Chips without a build: the ESP32-S2 and ESP32-P4, which have no Bluetooth radio, and the
  ESP32-C2, C5, C61 and H2, left for a later change.
- The licence texts written into the firmware's flash: they ship next to the builds, which is
  what the firmware's maker downloads.
- Version numbers for the gateway, and the `v0.x.y` tags the maintainer sets by hand.

## Impact

- New `esphome/rotisseur.yaml`, its checks under `esphome/tests/`, and
  `esphome/core-licences/` for cargo-about.
- `esphome/components/rotisseur/__init__.py`: the supported chips, a build per chip, the empty
  address.
- `scripts/build-core-c.sh`, the `justfile` (`esphome-build`, `esphome-check` per chip),
  `scripts/check-esphome-entities.py`, and a licence check shared with the app's.
- `.github/workflows/ci.yml` (the `esphome` job per chip) and a new
  `.github/workflows/release-esphome.yml`.
- `esphome/README.md`, the root `README.md` status table, `docs/ROADMAP.md` and its pending
  checks, `docs/RELEASE.md` for the gateway's releases.

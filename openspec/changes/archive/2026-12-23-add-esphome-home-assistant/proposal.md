# Proposal

## Why

Roadmap stage 4a, the first step of the gateway. The charger serves two Bluetooth clients and a
Thermomix takes one, so a home-automation system cannot monitor a cook without taking the
phone's place. An ESP32 running ESPHome, often already in the home as a Bluetooth proxy, can
hold that link and hand the values to Home Assistant through ESPHome's native API.

Stage 4 goes in small steps; this first one does Home Assistant only. It replaces
`add-esphome-gateway`, which held the whole stage in one change.

## What Changes

- An ESPHome external component, `rotisseur`, with one platform for the Thermomix Sensor. It
  reads the probe read-only and monitors the device the core claims from passive scans, or the
  one address the configuration names.
- Decoding, link state and cook progress come from the Rust core, linked into the firmware as a
  C static library; the component only relays Bluetooth events to it and its values to ESPHome.
- Home Assistant entities through the ESPHome native API, under one documented naming scheme.
- A silent connection is dropped and opened again.
- One example: the blocks to add to an existing ESPHome device on a classic ESP32, such as an
  M5Stack Atom Lite running a Bluetooth proxy, which keeps its own credentials.
- A CI job that builds the core for the ESP32 and compiles the example, required by the gate.

## Capabilities

### New Capabilities

- `gateway-component`: reading probes from an ESP32 running ESPHome and keeping the link
  through a cook, next to other Bluetooth uses of the board.
- `gateway-home-assistant`: what the gateway shows Home Assistant through the ESPHome native API.

### Modified Capabilities

None. Builds on `probe-drivers`, `thermomix-sensor-driver`, `link-state` and `cook-progress`.

## Out of scope

Each later step of stage 4 gets its own change; `design.md` lists what each takes over.

- A package that an existing configuration imports with `packages:`, prebuilt libraries at a
  tag, other chips, and the licence texts in the firmware: stage 4b.
- MQTT: stage 4c.
- The web server event stream: stage 4d.
- The app's gateway mode, and the stage 4 exit check with Home Assistant, MQTT and the app at
  once: stage 4e.
- Cook events as Home Assistant events.
- Home-automation recipes beyond the example: they belong to each installation.
- Writing to a probe through the gateway.

## Impact

- New `esphome/components/rotisseur/` (Python schema and C++ glue), `esphome/example.yaml` and
  the component's README.
- `core/`: a crate that exposes the core to C, the one exception to `unsafe_code = "forbid"`
  that decision 0004 plans, with a row in `docs/ARCHITECTURE.md` and the architecture test.
- `justfile`, `mise.toml` and `.github/workflows/ci.yml`: ESPHome pinned, `just esphome-check`,
  a third CI job `esphome` required by CI gate.
- `docs/ROADMAP.md`: stage 4 split into steps 4a to 4e.
- `openspec/changes/add-esphome-gateway/` goes, recast onto this change.

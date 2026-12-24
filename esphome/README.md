# Rotisseur gateway for ESPHome

An ESPHome component that monitors a Thermomix® Sensor from an ESP32 and shows its cook in Home
Assistant, through ESPHome's native API. The board can run ESPHome's Bluetooth proxy at the same
time. The component only reads the probe and never bonds; the Thermomix keeps driving the cook.

The component is a thin binding: the decoding, the link rules and the cook progress come from
Rotisseur's Rust core, the one the Android app links, built as a static library for the ESP32
([decision 0002](../docs/decisions/0002-core-technology.md),
[decision 0004](../docs/decisions/0004-core-bindings.md)).

## Requirements

- An ESPHome device of your own on a classic ESP32, with the ESP-IDF framework, already adopted
  in Home Assistant. The reference board is the M5Stack Atom Lite. The ESP32-S3, C3 and C6 come
  later.
- ESPHome 2026.12.0 or later; tested with 2026.12.0 and 2026.12.2.
- A checkout of this repository, with the tools from `just setup`: the library is built locally.

## Adding Rotisseur to an existing device

The gateway is not a device of its own: it adds to an ESPHome device you already run, such as a
Bluetooth proxy, which keeps doing what it did. [`example.yaml`](example.yaml) is the list of
blocks to add to that device's configuration, not a configuration on its own.

1. `just esphome-build` builds the core for the ESP32 into `esphome/components/rotisseur/lib/`,
   ignored by git. The first run installs Espressif's Rust toolchain through espup.
2. Add the example's blocks to the device's configuration, and `min_version: 2026.12.0` under its
   `esphome:`. Point `path:` under `external_components` at this checkout's `esphome/components`.
3. Install the configuration on the device as usual, over the air.

The device keeps its own name, board, `wifi:`, `api:`, `ota:` and `logger:`: Rotisseur adds no
credential and changes none. Rebuild the library after each update of the checkout. A package
that a device includes in one line comes in a later step.

### Blocks the device may already have

ESPHome refuses a key given twice, so a block the device already has is merged into it, never
added again. The example marks them MERGE:

| Block | What to merge |
| --- | --- |
| `esp32_ble` | `max_connections`, sized as in [Connection budget](#connection-budget) |
| `esp32_ble_tracker` | Nothing, unless its `scan_parameters` set a `window` close to the `interval`, as presence sensing often does: then add `connection_scan_window: 30ms`, so that the scan leaves the radio to the probe's connection |
| `bluetooth_proxy` | Nothing: the proxy keeps its settings. A device without a proxy leaves this block out |
| `debug`, `sensor` | `debug:` once, and the `debug` platform as one more item of the `sensor:` list |

A block that the device pulls in through `<<: !include` is replaced whole by a block of the same
name written in the device's file: copy the included content into the merged block.

## Configuration

```yaml
rotisseur:
  thermomix_sensor:
    - id: thermomix_sensor
      mac_address: !secret probe_mac # optional with one probe
      core_temperature:
        name: Core temperature
```

With one probe, `mac_address` is optional: without it, the gateway monitors the first charger it
hears; with it, only that one. With several probes, each needs a `mac_address`, all different;
ESPHome refuses the configuration otherwise. Each entity is optional and takes ESPHome's usual
sensor options.

## Entities

Names below are the example's. Home Assistant prefixes each identifier with the device's own name:
`<device>` stands for it, `my_proxy` for a device named `My proxy`. Dashboards and
automations can rely on them across updates.

| Key | Name | Home Assistant entity | Reads |
| --- | --- | --- | --- |
| `core_temperature` | Core temperature | `sensor.<device>_core_temperature` | °C, at the probe's tip |
| `ambient_temperature` | Ambient temperature | `sensor.<device>_ambient_temperature` | °C, at the probe's ceramic end: not the oven's temperature |
| `target_temperature` | Target temperature | `sensor.<device>_target_temperature` | °C, the target set on the Thermomix |
| `remaining_time` | Remaining time | `sensor.<device>_remaining_time` | Minutes, whole, rounded up |
| `cook_state` | Cook state | `sensor.<device>_cook_state` | `idle`, `target_set`, `cooking`, `target_reached`, `resting`, `ended`, `unrecognized` |
| `link_state` | Link state | `sensor.<device>_link_state` | `waiting`, `connected`, `silent`, `lost`, `docked` (diagnostic) |
| `incomplete_data` | Incomplete data | `sensor.<device>_incomplete_data` | `none`, or a frame problem's code and content, as `F1 · status` (diagnostic) |

A value the core does not have reads unknown, never zero: no temperature before the first
reading, no target before one is set. The remaining time reads 0 once the target is reached, and
unknown while there is no cook or no estimate yet.

The link state tells a finished cook from a failure: `docked` when the probe is back in its
charger, `lost` when it went out of reach mid-cook, `waiting` before the gateway has ever been
connected.

Incomplete data reads `none` until frames of one content keep being dropped: three in a row of the
probe's temperatures, cook status, cook setup or battery. It then reads the problem's code and that
content, as `F1 · status` for status frames that arrive cut short, until a frame of that content
arrives whole; a reconnection does not clear it. [`docs/PROBLEM-CODES.md`](../docs/PROBLEM-CODES.md)
lists the codes, the same the app shows.

## Connection budget

The board has one budget of Bluetooth connections, `esp32_ble.max_connections`, shared by the
proxy's slots and the probes: each `thermomix_sensor` takes one. The example sets 4: the proxy's
three default slots and one for the probe. ESPHome checks the sum when it compiles. A device
without a proxy sets one per probe.

## The charger's two clients

The Thermomix Sensor's charger serves two Bluetooth clients at once, and the Thermomix takes one.
With a Thermomix, a phone running the app and the gateway, one of the three waits: the gateway
keeps trying on each advertising packet, and its link state reads `waiting` until it gets in.

## Memory

The example adds the `debug` component's heap sensors, to watch the free memory before and
during a cook, on a board that keeps running everything it ran before.

# Design

## Context

See `proposal.md` for the motivation. Many homes already run ESP32 boards with ESPHome as
Bluetooth proxies; the gateway should join such a board rather than need a new one.

## Goals / Non-Goals

**Goals:**

- Import the component into an existing ESPHome configuration in a few lines.
- Run on a classic ESP32 next to a Bluetooth proxy.

**Non-Goals:**

- A custom firmware outside ESPHome.
- Cloud relays: everything stays on the local network.

## Decisions

- **Distribution**: `external_components` from `github://<owner>/rotisseur@<tag>`, plus an example
  package imported with `packages:`. Remote packages cannot look up secrets, so the package takes
  substitutions that the local configuration fills from its own `secrets.yaml`.
- **Framework**: ESP-IDF.
- **Connection budget**: `esp32_ble.max_connections` is shared between Bluetooth proxy slots and
  the probe client; the README gives the budget, and the example reserves one connection.
- **Scanning**: default scan parameters, since Wi-Fi and Bluetooth share one radio; aggressive
  scan settings are a known cause of Wi-Fi drops on proxies.
- **Memory**: the examples enable the `debug` component's heap sensors (free, largest block,
  minimum free), so the stage exit check can measure free memory during a cook.
- **Event stream**: the ESPHome web server `/events` stream sends every state on connection, then
  each change; with basic authentication when configured. Chosen over a WebSocket because ESPHome
  provides it natively.
- **MQTT**: standard ESPHome state topics, so any MQTT client reads them without Rotisseur.
- **Discovery in the app**: ESPHome devices announce themselves over mDNS; the app lists those
  exposing Rotisseur entities.

## Risks / Trade-offs

- [Proxy slots and the probe compete for connections] → documented budget, and the link state
  entity shows a refused connection.
- [Event stream identifiers changed format in ESPHome 2026.8] → the app accepts both formats, and
  the component documents its minimum ESPHome version.
- [Half-open links through busy radios] → the 30-second silence watchdog.

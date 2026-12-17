# Tasks

## 1. Component

Starts once `add-pairing-contract` is archived.

- [ ] 1.1 `esphome/components/rotisseur/` with the Thermomix Sensor platform, following the
  claimed device from passive scans (optional configured address), link watchdog and link
  state — verify: tests for every `gateway-component` scenario, and the fixture suite on the
  gateway decoder
- [ ] 1.2 Example configurations and package, with and without MQTT, with a Bluetooth proxy —
  verify: `just esphome-check` compiles every example for a classic ESP32 in CI
- [ ] 1.3 Component README: installation, connection budget, entity names, minimum ESPHome
  version — verify: maintainer review

## 2. Outputs

- [ ] 2.1 Native API, MQTT and event-stream outputs, several clients — verify: tests for every
  `gateway-outputs` scenario

## 3. App gateway mode

- [ ] 3.1 Discovery, event-stream and MQTT sources, source switch — verify: tests for every
  `app-gateway-mode` scenario, replaying recorded event streams

## 4. Exit

- [ ] 4.1 Stage 4 exit check: one ESP32 serves Home Assistant, an MQTT client and the app at the
  same time during a real cook, with its free memory measured; `just check` passes

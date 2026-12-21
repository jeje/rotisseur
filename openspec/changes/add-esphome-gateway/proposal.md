# Proposal

## Why

The charger serves two Bluetooth clients, and a Thermomix takes one. Several people following
the same cook, a home-automation system or a computer out of Bluetooth range need one client that
shares the values. Roadmap stage 4 delivers that gateway on an ESP32 running ESPHome, and the
app's gateway mode.

## What Changes

- A generic ESPHome external component that reads supported probes, read-only. It follows the
  device the core claims from passive scans, without a scan filter of its own.
- Outputs through the ESPHome native API, MQTT and the web server event stream; MQTT optional.
- An example package that an existing ESPHome device can import next to a Bluetooth proxy.
- The app's gateway mode: values from the gateway, no decoding, the same notification and alerts.

## Capabilities

### New Capabilities

- `gateway-component`: reading probes from an ESP32 and keeping the link.
- `gateway-outputs`: publishing probe values to every consumer.
- `app-gateway-mode`: following a cook through a gateway from the Android app.

### Modified Capabilities

None. Builds on `probe-drivers`, `thermomix-sensor-driver` and `cook-progress` from
`add-core-library`, on the discovery filter of `add-pairing-contract`, and on the notification
and alerts of `add-android-cook-notifications`.

## Out of scope

- The macOS app (stage 6), which will be another client of the same outputs.
- Home-automation recipes beyond a documented example: they belong to each installation.
- Writing to a probe through the gateway.

## Impact

- New `esphome/components/rotisseur/` and an example package under `esphome/`.
- `just esphome-check` compiles the examples in CI.
- The Android app gains a source switch and local-network discovery.

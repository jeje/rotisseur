# Proposal

## Why

The Android app, the ESPHome gateway and the macOS app must show the same values for the same
probe. Written once per platform, decoding and display rules would drift apart. Roadmap stage 2
builds the shared core they all rely on, starting with the Thermomix Sensor.

## What Changes

- A brand-free probe model: channels, optional cook status, battery, signal, capabilities.
- A driver contract: discovery, read-only connection, decoding, damaged-frame rejection.
- The first driver: Thermomix Sensor, as documented in `docs/PROTOCOL.md`.
- Cook progress rules shared by every client: "estimating" before the first estimate, an
  approximate time while estimates settle, then a countdown that smooths small corrections.
- Tests driven by the golden fixtures in `probes/thermomix-sensor/fixtures/`.
- The core technology is chosen by a short spike, recorded in `docs/decisions/`.

## Capabilities

### New Capabilities

- `probe-model`: brand-free description of a probe, its readings, cook status and capabilities.
- `probe-drivers`: how any probe type is discovered, connected read-only and decoded.
- `thermomix-sensor-driver`: reading the Thermomix Sensor through its charger.
- `cook-progress`: how a remaining-time estimate becomes what a person sees.

### Modified Capabilities

None.

## Out of scope

- User interface, notifications and Android services (stage 3).
- The gateway (stage 4) and the macOS app (stage 6).
- A remaining-time estimator for probes that do not compute one (stage 5).
- Setting a cook target on the probe: writing to the charger stays forbidden.

## Impact

- New `core/` module and `probes/thermomix-sensor/` description.
- New decision record `docs/decisions/0002-core-technology.md`.
- `just core-test` joins `just check` and CI.

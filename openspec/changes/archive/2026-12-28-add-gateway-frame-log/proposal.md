# Proposal

## Why

Roadmap stage 4, the gateway, in the service of the protocol follow-ups. Several questions of
`docs/PROTOCOL.md` wait for frames recorded during a real cook: the cook states `03` to `05` and
the resting phase, the remaining-time field against the TM7's screen, the batteries over a long
cook. The gateway already receives every frame it needs, on a board that stays near the charger
for the whole cook, but it keeps none: only the decoded entities reach Home Assistant, and the
Mac bench must sit next to the oven to record.

This change lets the gateway write each frame it receives into the device's log, when its
configuration asks, so that the next cook it monitors leaves the raw frames behind, read with
`esphome logs` and turned into a fixture once reviewed.

## What Changes

- A probe's configuration takes `dump_frames`, off by default, as in ESPHome's own frame
  components; the package turns it on with a substitution, `rotisseur_dump_frames`, and the
  probe's configuration lines at startup show it.
- With `dump_frames` on, at the logger's `DEBUG` level, which is ESPHome's default, the gateway logs
  one line for each frame it receives from the probe, notification or read alike: the
  characteristic, by the first 8 hexadecimal digits of its UUID as `docs/PROTOCOL.md` names it, the
  frame's length, and its bytes in hexadecimal.
- The line is written before the core decodes the frame, so that a frame the core drops still
  shows, next to the warning that already says why.
- The line carries no device address and no identifier: the gateway's log stays shareable.
- A device that sets the gateway's level above `DEBUG` (`logs: rotisseur: INFO`), or its whole
  logger above it, gets no line, and the formatting is compiled out.
- The package's header and the gateway's README say how to turn the log on and how to read it.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `gateway-component`: a new requirement, "Frame log", for the line the gateway writes for each
  frame it receives.

## Out of scope

- The cook that uses the log: a field check, in the Pending checks of `docs/ROADMAP.md`, which
  waits for the maintainer's go-ahead for the update over the air.
- Updating a board, over the air or by cable.
- Writing the frames anywhere but the device's log: no Home Assistant entity, no file on the
  board, no MQTT.
- A frame log in the Android app or the Mac app: the Mac bench already records frames.
- Turning a log into a fixture: a manual step, after the maintainer's review, which the Pending
  check describes.
- Naming the characteristic by the driver's name, such as `EstimatorCookStatus`: the component
  knows only UUIDs, and a copy of the driver's name table in C++ would drift from the core's.

## Impact

- `esphome/components/rotisseur/__init__.py`: the `dump_frames` key.
- `esphome/components/rotisseur/thermomix_sensor.cpp` and `.h`: the log line, its byte cap and
  its setting.
- `esphome/rotisseur.yaml`: the `rotisseur_dump_frames` substitution and header comments; publishing
  the next `esphome-N` release after the merge, as every change to the package does.
- `esphome/README.md`: a "Frame log" section, and the substitution among the package's settings.
- `esphome/tests/`: a case with the log on, and the default checked off.
- `docs/ROADMAP.md`: a Pending check for the cook that uses the log.

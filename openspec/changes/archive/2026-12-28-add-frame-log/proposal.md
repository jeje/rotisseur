# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. The first real cook followed on a phone kept no raw
frame ([log](../../../../docs/research/2026-12-27-brioche-cook.md), "No raw frames"): the phone's HCI
log cannot be read without root, and its bug report holds only the last minutes. So the protocol
follow-ups that need a cook stay open: the bytes of cook states `03` to `05` and of the rest, the
charger's remaining-time field next to what the TM7 shows (`docs/PROTOCOL.md` § 6, question 11),
and the charger battery's course. The next cook is followed with the release build, the only one on
the phone; the frames must come from it, over adb, without leaving the phone otherwise.

## What Changes

- The Android app writes each frame it receives from the probe to its log, one line per frame,
  under its own tag, when that tag is enabled from adb. Off by default, and nothing is logged then.
  It works in the release build; the app has no setting or screen for it.
- Each line gives the characteristic's name, the frame's length, its bytes in hex and the time
  since the link first connected, never the time of day, the device's address or its name. The
  link's connections, disconnections and the MTU granted get a line each.
- Each driver lists the names of the characteristics it knows, the names of the protocol
  document. The core writes the lines, from those names and a clock reading, and the bindings
  give the same lines to the app: the app only decides whether to write them, and where.
- `docs/DIAGNOSTICS.md` gives the adb commands: enable, read to a file kept outside the
  repository, disable, and the conversion of a capture into a fixture for the maintainer's review.
  The roadmap's pending checks and protocol follow-ups point to it.

## Capabilities

### New Capabilities

- `frame-log`: the raw frame log a client writes on request: off by default, one line per frame,
  what a line holds and what it never holds.

### Modified Capabilities

- `probe-drivers`: a driver names each characteristic it knows.
- `core-bindings`: the bindings write the same frame log lines as the core.

## Out of scope

- Subscribing to more characteristics. `ProbeBattery`, `ProbeRssi` and `ChargerTemp` are not in
  the connection script, so the log does not hold them; adding one changes the driver and is a
  question for the maintainer.
- The gateway: ESPHome already logs at debug level, and its component is unchanged.
- Any setting or screen in the app, any upload, share or file written by the app.
- The fixture format: a capture is converted by a documented command, and enters `probes/` only
  after the maintainer's review.
- What the app decodes, shows or alerts on: unchanged.

## Impact

- `core/domain`: `Driver::characteristic_names` in the driver contract.
- `core/drivers/thermomix-sensor`: returns its eight names.
- `core/rotisseur`: `AnyDriver` forwards the method; a `frame_log` module writes the lines,
  without allocating; its tests read names through the driver.
- `core/uniffi`: a `FrameLog` object over the core's.
- `android/app`: `FrameLogcat` in the `system` package, the guard and the write, called from
  `GattProbeLink`; its tests. `MonitorService`, the notifications and `:monitoring` are unchanged.
- Docs: `docs/DIAGNOSTICS.md`, `docs/ROADMAP.md`, the brioche cook's log, `README.md`, `AGENTS.md`.

# Tasks

The raw frame log for the next cook: written by the core, enabled from adb, read from logcat. The
cook that reads it is a field check, in the roadmap's Pending checks.

## 1. Core

- [x] 1.1 `Driver::characteristic_names` in the driver contract, the Thermomix Sensor's eight names,
  `AnyDriver` forwarding them — verify: `probe-drivers` › "Characteristics a driver uses" and
  "Names of the recordings" in `core/rotisseur/tests/probe_drivers.rs`, which reads the recordings'
  names through the driver, with a check that no name needs JSON escaping
- [x] 1.2 The `frame_log` module of `rotisseur-core`: the origin, the lines of the connection, the
  MTU, a frame and the disconnection, formatted by `Display` without allocating — verify:
  `frame-log` › "Frame of a named characteristic", "Characteristic the driver does not name",
  "Reconnection" and "Connection, MTU and disconnection" on a deterministic clock, and every
  recorded frame's line read back by `serde_json` into the fixture's `t`, `char` and `hex`, with
  `len` its length and no other field
- [x] 1.3 The `FrameLog` object of the bindings — verify: `core-bindings` › "Recorded frames through
  the bindings" and "Unknown driver key" in `core/uniffi/tests`

## 2. Android

- [x] 2.1 `FrameLogcat` in the app's `system` package: the core's line written under the tag
  `RotisseurFrames` when the tag is loggable at debug level, the core's `connected` called even
  when it is not — verify: Robolectric tests `frame-log` › "Log off" and "Log enabled", and the
  tag's default level reading as off, on the oldest and a recent Android
- [x] 2.2 `GattProbeLink` gives the log its connections, the MTU granted, each frame and the end of
  each connection, with the clock reading it gives `:monitoring` — verify: the app's build, unit
  tests and lint pass; `MonitorService`, the notifications and `:monitoring` are unchanged
- [x] 2.3 Phone check by adb on `org.rotisseur.debug`, without a cook: the tag's property read
  first, the log enabled, disabled and silent while off, the property put back, the debug build
  uninstalled — verify: the steps and their outcome in the pull request description

## 3. Docs

- [x] 3.1 `docs/DIAGNOSTICS.md`: enable, read to a file kept outside the repository, disable, the
  global tag to check, the buffer, and the conversion of a capture into a fixture candidate for
  the maintainer's review — verify: `just repository-check` passes
- [x] 3.2 `docs/ROADMAP.md` (stage 3, the pending check of the next cook, the protocol follow-ups
  it can settle), the brioche cook's log, the README's "Under the hood" and `AGENTS.md`'s "Read
  when" table point to it — verify: `just repository-check` passes, links included

## 4. Integration

- [x] 4.1 `just check` passes

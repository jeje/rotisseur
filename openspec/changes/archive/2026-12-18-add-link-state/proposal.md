# Proposal

## Why

Roadmap stage 3 (Android app v1, direct mode) needs to know whether the probe is still heard, and
why not when it is not: background following (`cook-following`) shows it, and the probe lost alert
(`cook-alerts`) depends on it. The gateway of stage 4 needs the same answer for its silence
watchdog and its link state entity. Today the core only says how one connection ended
(`Disconnection`); each client would write its own rule for silence, docking and reconnections,
and the two would drift. This change defines the link state once, in the core, checked against
the recorded fixtures before any client depends on it.

## What Changes

- A new crate, `rotisseur-link` in `core/link/`, `no_std` and allocation-free: a `LinkTracker`
  follows the link with one probe across connections. The client feeds it the opening of a
  connection, the snapshot after each frame and the disconnection as the driver reports it, and
  asks `state(now)`, which answers `Waiting`, `Connected`, `Silent { since }`, `Lost` or `Docked`,
  and `last_heard()`, when the probe last sent new values.
- The probe is heard when it sends new values: a channel measured by the probe is received again.
  A damaged frame, or a frame from the charger alone, does not count.
- The Thermomix Sensor driver takes no temperature from a status frame in which the charger
  reports the probe out of its reach: the charger then repeats its last values (`docs/PROTOCOL.md`
  § 4.2, byte 0, from two recordings of 2026-12-18). Without this, a probe out of reach would never
  turn silent.
- A recording of the probe taken out of its charger's reach joins the Thermomix Sensor fixtures,
  with its research log; `docs/PROTOCOL.md` records what it shows, and § 1.1 now rests only on
  community projects free of decompiled code.
- **BREAKING** for driver implementers: the driver contract gains `silent_after_millis()`, how
  long a connection may go without new values before it counts as silent. Each driver declares
  its own; the Thermomix Sensor declares 10 s, from its recordings.
- `rotisseur-core` re-exports the crate as `link`.
- `CONTEXT.md` names the link state, heard, silent and lost.

## Capabilities

### New Capabilities

- `link-state`: whether a probe is heard, across connections, and why not when it is not: not yet,
  silent on an open connection, lost, or docked, with the time it was last heard.

### Modified Capabilities

- `probe-drivers`: every driver declares its silence threshold, and no recording of its probe goes
  that long without new values while it stays within reach.
- `thermomix-sensor-driver`: a status frame in which the charger reports the probe out of its reach
  brings no temperature and no signal.

## Out of scope

- The link state across the bindings: added with background following (step 7 of stage 3), which
  constructs it from the driver key. `DriverInfo` keeps its fields.
- What clients do with the link state. The probe lost alert (60 s, during a cook, once, never when
  docked) stays in `cook-alerts`, step 9 of stage 3. The 30-second silence watchdog and the link
  state entity stay in `gateway-component`, stage 4. Those changes keep their rules and refer to
  `link-state` when they are taken up; they are not edited here.
- Connection management: scanning, reconnecting and connections the charger refuses stay with the
  clients.
- What the charger sends while it has lost the probe during a cook: both recordings have none
  running (`docs/PROTOCOL.md` § 6, question 4). The cook status stays as last reported.

## Impact

- New crate `core/link/`, a workspace member; it depends on `rotisseur-model` and
  `rotisseur-driver` only, so the architecture test holds unchanged. The RISC-V build of
  `rotisseur-core` takes it in and stays `no_std`.
- `core/driver`: the `Driver` trait gains a required method.
- `core/drivers/thermomix-sensor`: declares its threshold, with the measured gaps, and skips the
  status frames in which the charger reports the probe out of its reach.
- `probes/thermomix-sensor/fixtures/`: the out-of-reach recording and its row in the README. Every
  test that replays all recordings replays it too.
- `docs/research/2026-12-18-out-of-reach.md`, new; `docs/PROTOCOL.md` § 1, § 1.1, § 4.2 and § 6.
- `core/rotisseur`: `AnyDriver` relays the method; the crate re-exports `link`.
- `CONTEXT.md`, `docs/ARCHITECTURE.md` (crate graph and table).

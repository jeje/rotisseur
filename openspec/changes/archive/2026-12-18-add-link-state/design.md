# Design

## Context

See `proposal.md` for why. What the core offers today:

- `Session::on_disconnected` returns `Disconnection::ProbeDocked` or `Disconnection::Lost`, for
  one connection; nothing follows the link across connections.
- A `Snapshot` holds, per channel, `received_at` and `measured_by_probe`, and `docked` once the
  charger has said. A damaged frame leaves the snapshot unchanged (`probe-drivers`, "Damaged
  frames rejected").
- `Timestamp` is milliseconds on a monotonic clock the client chooses; the core reads no clock.
- Shared crates (`rotisseur-model`, `rotisseur-driver`, `rotisseur-cook-progress`) are `no_std`
  and allocation-free, and the architecture test forbids them any dependency on a crate under
  `core/drivers/`. `just core-test` builds `rotisseur-core` for `riscv32imc-unknown-none-elf`.

Protocol facts the design relies on (`docs/PROTOCOL.md`):

- The probe talks to the charger, which relays it (§ 1, established). The charger answers on its
  own: its battery report (`M+Battery`) is the charger's, not the probe's.
- Docking: the charger reports the probe in, then closes the link about 5.5 s later (§ 1 and
  § 4.5, established in both recorded sessions).
- Out of the charger's reach, the connection stays open and the charger goes on sending status
  frames about every second. They repeat the last temperatures: unmarked for about 7 s, then
  marked by byte 0 = `01` until the probe returns (§ 4.2, established in two recordings of
  2026-12-18). `StatusCmd` turns `01` as well, but it does the same on docking (§ 4.5), so it
  cannot tell the two apart.

## Goals / Non-Goals

**Goals:**

- One definition of the link state, in a `no_std`, allocation-free crate the gateway's firmware
  can take in, checked on the recorded fixtures.
- A pure query: the same calls at the same times give the same answers on every client.

**Non-Goals:**

- Timers, callbacks or events: the client asks when it needs to.
- Any rule about what to do with the state (alerts, watchdogs, reconnection).

## Decisions

### 1. The probe is heard when it sends new readings

`update(snapshot)` takes the latest `received_at` among the channels `measured_by_probe`. If it
is later than `last_heard`, the probe was heard then. A status frame or a temperature frame that
repeats the same value still counts: a probe at a steady temperature sends the same values.

Whether a frame brings readings is the driver's call, from its probe's protocol. Out of reach,
the Thermomix Sensor's charger goes on sending status frames that repeat the last temperatures;
once it marks them (§ 4.2, byte 0 = `01`), the driver takes no reading from them
(`thermomix-sensor-driver`), so they leave `last_heard` where it was. The link state reads
`received_at` only, and knows nothing of byte 0.

Why: the charger relays the probe and answers on its own, so a frame alone does not prove the
probe is there; readings the driver takes from it do.

Alternatives: any valid frame (rejected: the charger's status frames would keep a probe out of
reach "connected" for as long as it stays away); a change of value (rejected: a probe at a steady
temperature would look silent); `StatusCmd` turning `01` (rejected: it does the same on docking,
§ 4.5); the link state reading byte 0 itself (rejected: it would name a probe's protocol, and the
architecture test forbids it).

### 2. Two clocks: last heard, and silence per connection

- `last_heard()` is the time of the last new readings, across connections. Only new readings move
  it; a connection that opens or ends does not.
- `Silent { since }` is per connection: `since` is the later of the connection's opening and its
  last new readings, and the connection is silent once `now - since` reaches the threshold.

Why: the gateway's watchdog drops a connection that stays silent. If silence were counted from
`last_heard`, every reconnection after a gap would be silent at once and dropped before its first
reading. The app's probe lost alert needs the opposite: how long since the probe was last heard,
however often the link reconnects. Each client reads the clock it needs.

### 3. Five states, decided in order

`state(now)` answers, first match wins:

```text
connection open?
 +-- yes: probe reported docked on it (latest snapshot)?   -> Docked
 |        new readings on it, less than threshold ago?      -> Connected
 |        less than threshold since since?                  -> state before it (Waiting,
 |                                                             Lost or Docked)
 |        otherwise                                         -> Silent { since }
 +-- no:  no connection ended yet                           -> Waiting
          last one ended ProbeDocked                        -> Docked
          last one ended Lost                               -> Lost
```

Docked comes first so that the probe's last readings, in the 5.5 s before the charger closes the
link, never bring back `Connected`. A connection closed before any reading is `Lost`, with
`last_heard()` still `None`. A connection the charger refuses (§ 1: two centrals at once) never
opens, so the tracker never sees it: that stays with the client.

Alternatives: one `Lost { for_millis }` state for every case (rejected: the alert must never
fire on a docked probe, and the gateway's entity shows why the probe is not heard); adding
`Reconnecting` (rejected: the client knows it is reconnecting; the core only knows what it was
told).

### 4. The threshold is the driver's: `Driver::silent_after_millis()`

A required method on `Driver`, without a default, so every driver states it. The Thermomix
Sensor returns 10 000 ms. `AnyDriver` relays it.

Why 10 s for the Thermomix Sensor (a choice, not a protocol fact): status frames come about every
second and temperature frames about every 2 s (§ 4.1, § 4.2). In the recordings, the longest gap
between two new readings, as the driver records them, is 1.32 s in the TM7 cook and 4.05 s in
the desk session. 10 s is more than twice the worst gap, and under the gateway's 30 s watchdog,
so a watchdog that waits for `Silent` still acts in time. The `probe-drivers` scenario checks it
on every recorded file.

Alternatives: one constant in the core (rejected by the maintainer: a probe with a slower rate
would look silent); a parameter of `LinkTracker::new` (rejected: each client would pick its own
value, which is what this change removes); an associated constant (rejected: `AnyDriver`
dispatches at run time, and the other `Driver` items are methods).

### 5. A crate of its own: `rotisseur-link`

`core/link/`, on the model of `rotisseur-cook-progress`: `no_std`, no allocation, depends on
`rotisseur-model` and `rotisseur-driver`; the Thermomix Sensor driver and `rotisseur-testkit`
only as dev-dependencies, for the fixture tests. `rotisseur-core` re-exports it as `link`.

```rust
pub enum LinkState { Waiting, Connected, Silent { since: Timestamp }, Lost, Docked }

pub struct LinkTracker { /* a few Option<Timestamp>, u64, bool: no heap */ }

impl LinkTracker {
    pub fn new(driver: &impl Driver) -> Self;
    pub fn on_connected(&mut self, at: Timestamp);
    pub fn update(&mut self, snapshot: &Snapshot);
    pub fn on_disconnected(&mut self, disconnection: Disconnection);
    #[must_use] pub fn state(&self, now: Timestamp) -> LinkState;
    #[must_use] pub const fn last_heard(&self) -> Option<Timestamp>;
}
```

The client calls `on_connected` when a connection opens, `update` with the session's snapshot
after each frame, and `on_disconnected` with what the session returned. Times use
`Timestamp::millis_since`, which saturates, so a time given out of order never panics.

Alternatives: in `rotisseur-model` (rejected: the model holds values, not behaviour over time);
in `rotisseur-cook-progress` (rejected: a different concern, with its own clients); inside
`Session` (rejected: a session is one connection, and the link spans several).

### 6. A plain `enum` and `match`, no state machine crate

The state is a pure function of a few timestamps and the last disconnection, evaluated on
demand; there are no transitions to drive. statig (`no_std`, no allocation, MIT) was considered
and rejected as oversized for that. A comment on `state` gives the order of decision 3.

### 7. Bindings unchanged

`rotisseur-uniffi` exposes nothing new here. Background following (stage 3, step 7) adds the
link state to the bindings, built from the driver key as `ProbeSession` is. `DriverInfo` lists
its fields one by one, so the new trait method does not change it.

### 8. Tests

At the crate's boundary, in `core/link/tests/`, on a deterministic clock:

- each recorded frame file in which the probe stays within reach, replayed through the Thermomix
  Sensor driver: connected, then docked, never silent or lost;
- the out-of-reach recording: connected, silent 10 s after the last unmarked status frame, since
  that frame, connected again at the first status frame after the return, then docked, never lost;
- the TM7 cook cut at 1000 s, then reconnections with and without readings;
- damaged frames and the charger's recorded battery report, which leave `last_heard` unchanged;
- the threshold edges, at `since + threshold - 1 ms` and `since + threshold`.

The `probe-drivers` scenario runs in `core/rotisseur/tests/`, over every driver of the registry
and every recorded frame file in which the probe stays within reach. `rotisseur-testkit` names the
out-of-reach recordings, so that every test leaves them out the same way. The Thermomix Sensor
driver's tests check the marked status frames on the same recording.

Outside the loss, readings in the out-of-reach recording are at most 1.08 s apart, under the
4.05 s of the desk session: the threshold of decision 4 holds on it.

## Risks / Trade-offs

- [Out of reach, the charger repeats the last temperatures for about 7 s before it marks its
  status frames, and those unmarked frames count as new readings] → the link turns silent about
  16 s after the probe's last own temperature frame (15.8 s and about 16 s in the two
  recordings), still under the gateway's 30 s watchdog. Telling those frames apart would mean
  comparing values, which a probe at a steady temperature defeats.
- [The cook status during a loss is unknown: neither recording has a cook running] → the driver
  keeps the cook status as last reported; a recording of a loss during a cook would confirm or
  change that.
- [A driver's threshold is too short for a probe that pauses, or a future firmware that slows
  down] → the `probe-drivers` scenario fails on any recording with a longer gap; a new recording
  that shows one raises the threshold in the driver.
- [If status frames stop while temperature frames go on, the Thermomix Sensor driver takes
  temperature frames again only 5 s after the last status, so readings may pause for 5 s plus
  one temperature interval: about 7 s, up to 9.98 s with the longest recorded interval (4.98 s).
  A hypothesis: no recording shows status frames stopping] → 10 s still covers it; a recording
  that shows it would raise the threshold, or shorten that 5 s.
- [A new connection after docking that brings nothing turns silent] → accepted: a connection
  that brings nothing is one the client must act on. If the charger reports the probe docked on
  it, the state stays docked.
- [Breaking change to `Driver`] → every implementer is in this repository; the compiler lists
  them.

## Migration Plan

None: no client reads the link state yet.

## Open Questions

- What bytes 0 = `03` and `05` mean exactly (§ 4.2, § 6 question 2): both bring fresh
  temperatures on the probe's return, and the driver takes them as it takes `00`.
- What the charger sends while it has lost the probe during a cook (§ 6 question 4).

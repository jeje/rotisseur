# Design

## Context

See `proposal.md` for why. What the core offers today:

- `Snapshot` holds the latest readings, each with `received_at`, and `cook: Option<CookStatus>`
  with the state, the target, the remaining time and `elapsed_cooking_seconds`. A session just
  opened has no cook yet.
- `rotisseur-link`: `LinkTracker` follows the link across connections; `state(now)` says whether
  the probe is docked, and `last_heard()` when it last brought new readings.
- `rotisseur-cook-progress`: `CookProgress` keeps a private `target_reached` flag. The target
  reached state sets it; resting, ended and unknown states keep it; idle, target set and cooking
  clear it.
- `Timestamp` is milliseconds on a monotonic clock the client chooses; the core reads no clock.
  Shared crates are `no_std` and allocation-free, and the architecture test forbids them any
  dependency on a crate under `core/drivers/`.
- `cook-alerts` (in `add-android-cook-notifications`) holds today both when to alert and how.

Protocol facts the design relies on (`docs/PROTOCOL.md`):

- The cook states the Thermomix Sensor reports: `00` idle, `01` target set, `02` cooking, `06`
  target reached; `03` to `05` are a hypothesis (resting) and map to unknown (§ 4.7).
- The probe's elapsed cooking time counts from the start of state `02` and goes on after the
  target (§ 4.2, bytes 18-21, established). In the recorded cook it reads 1594 s at the first `06`
  status and 1757 s at the last one, 163 s later.
- The idle status that follows a cook reports no target (§ 6, question 8, a choice of the driver).
- Out of its charger's reach, the charger keeps the client connected and the link turns silent,
  never lost (§ 1, established by two out-of-reach tests). What the charger reports about a
  running cook meanwhile is unknown (§ 6, question 4).

## Goals / Non-Goals

**Goals:**

- One definition of when to alert, in a `no_std`, allocation-free crate the gateway's firmware
  can take in, checked on the recorded fixtures and a deterministic clock.
- Each event handed out once by the core, so that no client keeps its own "already alerted"
  flags.

**Non-Goals:**

- Acknowledgement: the person acknowledges an alert in the client, which stops its sound; the core
  does not hear of it.
- Persistence across restarts: a tracker started afresh raises an alert again once (`cook-events`,
  "Each event handed out once").

## Decisions

### 1. Each call returns the events it raised

```rust
pub enum CookEvent { TargetReached, ProbeLost, ProbeFound, CookEnded(CookSummary) }

pub struct CookSummary {
    pub target_celsius: Option<f32>,
    pub target_reached: bool,
    pub time_to_target_seconds: Option<u32>,
    pub peak_core_celsius: Option<f32>,
}

pub struct CookEvents { /* a few Option<Timestamp>, Option<f32>, bool: no heap */ }

impl CookEvents {
    #[must_use] pub const fn new() -> Self;
    pub fn on_snapshot(&mut self, snapshot: &Snapshot, now: Timestamp, link: &LinkTracker)
        -> impl Iterator<Item = CookEvent> + use<>;
    pub fn tick(&mut self, now: Timestamp, link: &LinkTracker)
        -> impl Iterator<Item = CookEvent> + use<>;
    #[must_use] pub const fn time_to_target_seconds(&self) -> Option<u32>;
}
```

The client calls `on_snapshot` with the session's snapshot after each frame, once it has fed the
link, and `tick` on the timer it already runs to refresh the notification: when the probe stops
sending, nothing else brings the time to the core, which compares it with when the probe was last
heard. `on_snapshot` follows the cook and decides target reached and cook ended; both decide probe
lost and found, which depend on the time and the link. Each call returns the events it raised, at
most one of each kind, in a fixed order: probe found, target reached, cook ended, probe lost. The
iterator runs over an array of options, four slots for `on_snapshot` and two for `tick`, flattened,
as `Channels::iter` does: no heap, no list type of our own, and it borrows nothing, so the client
may call the tracker again while it holds the events. `time_to_target_seconds` gives the time to
target of the cook under way once known (decision 6), for the target screen.

Why: "once" lives in the core, so every client alerts at the same moments; the gateway needs no
other rule than the app's. A returned value leaves the client nothing to drain, and a test reads
what each call raised.

Alternatives: a state the client reads (`target_reached: bool`, `probe_lost: bool`; rejected: each
client would compare it with the previous one to find what is new, the logic this change takes
out of the clients); pending events the client drains with a `poll` after each `update` (rejected:
two calls where one suffices, and an event left pending when the client forgets to drain);
callbacks, such as a listener trait the client implements, which UniFFI supports as a foreign
trait (rejected: a returned value has no re-entrancy and no listener to keep alive across the
bindings, a test reads it directly, and the firmware needs no `dyn` object); `heapless::Vec`
(rejected: a dependency for what an array of options does in `core`).

### 2. The link comes from `LinkTracker`, borrowed

`on_snapshot` and `tick` read `link.last_heard()` and whether `link.state(now)` is docked. The
client already holds the tracker; background following (step 7) puts both in one per-probe object.

Alternatives: `CookEvents` owning its own `LinkTracker` (rejected: the client would feed two
trackers the same calls, or one through the other); the client passing `last_heard` and a docked
flag (rejected: one more place where a client could pass the wrong value).

### 3. The target reached rule moves into the model

`CookState` gains `target_reached()`, which says whether a cook that had reached its target still
counts as done in this state: `Some(true)` for target reached, `Some(false)` for idle, target set
and cooking, `None` for resting, ended and unknown, which keep what the states before said.
`CookProgress` and `CookEvents` both call it; `CookProgress` behaves as before.

Why: the display shows done and the alert fires at the same moments, by construction.

Alternatives: `rotisseur-cook-events` depending on `rotisseur-cook-progress` (rejected: the flag is
private there, and the two concerns have their own clients); writing the rule twice (rejected:
they would drift).

### 4. A cook under way, and a cook that started cooking

`on_snapshot` reads `snapshot.cook`; a snapshot without one changes nothing. The cook is **under way**
while the latest state is target set, cooking, target reached, resting, or unknown after one of
them, as `CONTEXT.md` defines a cook; after an ended state, target reached and resting start no
cook and raise no event until an idle, target set or cooking state. It **started cooking** once a
state of cooking, target reached or resting is seen. When an idle or ended state follows a cook
that started cooking, the cook-ended event is raised, and the tracker starts over for the next
cook.

A tracker started afresh on a cook already at its target counts it as started cooking, so the cook
ended event follows, with no time to target (`cook-events`, "Cook summary").

### 5. Probe lost: more than 60 seconds unheard, a constant of the core

During a cook under way, `on_snapshot` and `tick` raise probe lost when `now` is more than
60 000 ms after the latest of the `now` of the first snapshot that reported the cook,
`link.last_heard()` if the probe was ever heard, and the last `now` at which `link.state(now)` was
docked, unless it is docked at `now`: a probe heard before its cook began, or taken out of its
charger, is not lost at once. The tracker keeps that last docked `now` itself, since the link
keeps no time of docking. A new connection reports how the last one ended until it brings a
reading or turns silent, so a probe taken out of its charger is found docked until then, and the
tracker learns it at its calls only: with a timer every second, the silence starts at most a
second early. They raise it once, and probe found at the
first call that sees `last_heard()` move past the time the silence began, the link docked, or the
cook no longer under way, so that a client always withdraws its alert. `on_snapshot` decides
probe found after following the cook, so that a cook that ends withdraws the alert in the same
call.

Why a constant, not a driver method like `silent_after_millis()`: the silence threshold follows a
probe's sending rate; 60 seconds is how long a person can be left unaware during a cook, the same
for every probe.

Why `last_heard()` rather than `LinkState::Lost`: out of reach, the connection stays open and the
link turns silent, never lost; on the recorded cases a rule on `Lost` would never fire.

### 6. Time to target: the probe's own count, at the change seen

When a snapshot in the target reached state follows one in the cooking state, the time to target
is that snapshot's `elapsed_cooking_seconds`: 1594 s, 26 min 34 s, in the recorded cook. It stays
`None` when the tracker did not see that change, a state not yet understood in between included:
states 03 to 05 may follow a target that a gap hid. A cook taken back to cooking clears it, and the
next change sets it again: the summary gives the last one, which goes with the last target.
`time_to_target_seconds()` gives the same value while the cook is under way, from the frame that
brought it: the target screen shows it to the nearest minute, 27 min in the recorded cook.

Why the probe's count: it starts with cooking, on the probe's side, and the recorded cook shows it
within 0.4 s of the time between the frames. A tracker started afresh, or a cook the tracker
joined late, has no start time of its own, and the probe's count at a later target reached frame
includes the time past the target.

### 7. Peak core, from the start of cooking to the end

The summary keeps the highest core reading received from the start of cooking, the first snapshot in
a cooking, target reached or resting state, to its end, and none the session held from before, and
the last target the cook reported, since the idle status that ends it reports none. In the recorded
cook the core peaks at 69.8 °C, 4.8 °C over the 65 °C target, then falls to 35.8 °C at the end, once
the probe is out of the food: the last core would tell nothing.

### 8. Overshoot left out

The Thermomix shows a red warning when the core goes far past the target, as the maintainer has
seen. The recorded cook reached 4.8 °C over its target with no field that looks like a flag: in
its `06` statuses only the temperatures, bytes 8-9, the counters, the signal and the CRC change,
bytes 6-7 stay at `0x0814` (64.6 °C), and `EstimatorCookSetup` stays `06200800000000`. No
recording shows the warning itself. A bench test (`docs/PROTOCOL.md` § 6, question 9) will leave
the probe in the food past the target until the warning shows, note the time and the core
displayed, and record every characteristic. Then an OpenSpec change will either map a signal
from the driver into the model, as for the target reached state, or add a margin to the driver
contract, as `silent_after_millis()`.

### 9. A crate of its own, no bindings yet

`core/cook-events/`, on the model of `rotisseur-link`: `no_std`, no allocation, depends on
`rotisseur-model` and `rotisseur-link` only, since the rules read a snapshot and a link;
`rotisseur-driver`, the Thermomix Sensor driver and `rotisseur-testkit` only as dev-dependencies,
for the fixture tests. `rotisseur-core` re-exports it as `cook_events`. A plain `struct` and
`match`, as in `rotisseur-link`: a few flags and times need no state machine crate.

`rotisseur-uniffi` exposes nothing new: the per-probe object of step 7 will hold the session, the
link, the cook progress and the cook events, and hand the client the events to show.

### 10. Tests

At the crate's boundary, in `core/cook-events/tests/`, each test named after its `cook-events`
scenario, on a deterministic clock:

- the recorded cook, replayed through the Thermomix Sensor driver, `on_snapshot` after every
  frame and `tick` every second: one target reached event at the first `06` frame and one cook
  ended event at the idle frame, and no other, with a 65 °C target, reached, 26 min 34 s and a
  69.8 °C peak; the time to target given from the first `06` frame on, and not before;
- the out-of-reach recording, `on_snapshot` after every frame and `tick` every second: no cook,
  so no probe lost event, although the probe goes unheard for 309 s;
- synthetic snapshots for the edges: lost at 61 s and not at 60 s, silent on an open connection,
  heard before the cook, never heard, docked on an open connection and after it closes, taken out of
  its charger, found again, docked after the loss, a cook ended during the loss, lost between
  connections, a restart after the target, unknown, cooking, resting and ended states after the
  target, back to cooking after the target then the end, an unknown state before the target, a core
  received before cooking, a connection gap across the target, a cook stopped before its target, one
  ended before its target then taken up again, a target set then cleared, ended then idle, and the
  events of one call in their order.

## Risks / Trade-offs

- [A connection gap that spans the target: the first status after it is read from the setup and
  carries no count, and the next one's count may include the time since the target] → the time
  to target waits for that count, and is too long by at most the gap; it is a summary, not an
  alert.
- [The client drops the events a call returned] → they are lost: no call returns them again. The
  per-probe object of step 7 hands them on as it receives them, and Rust warns of an iterator
  left unused.
- [A tracker started afresh alerts again for a target already reached] → accepted: an alert lost
  with the app is worse than a repeated one.
- [What the charger reports about the cook while it has lost the probe is unknown] → the cook stays
  as last reported, so a probe lost during a cook keeps it under way; a recording of a loss during
  a cook would confirm or change that.
- [A probe put back in its charger during a cook: what the charger then reports about the cook
  is unknown] → docking does not end the cook: it stays under way, with no probe-lost event while
  docked, until an idle or ended state; the app stops following at docking (`cook-following`),
  so it hands out no cook-ended event then. A recording of a probe docked mid-cook would confirm
  or change that.
- [A connection gap that hides the idle, target set or cooking state after an ended one] → the
  tracker still holds the cook over, so the next cook raises no target-reached event until one of
  those states comes. Latent: no driver maps a state to ended yet; settle it with the first one
  that does.
- [A target set just after a cook done, with no idle state between] → it is the same cook, taken
  back: its next target reached raises an event, and one cook-ended event closes both, with the
  peak of both and the last target. Kept until a recording of a target changed after `06`
  (`docs/PROTOCOL.md` § 6, question 10) tells a changed target from a new cook.
- [A connection gap that hides both the end of a cook done and the start of the next, the first
  status after it being target reached] → the new cook merges into the old one: no target-reached
  event, and one cook-ended event with the peak of both. The display shows the same: nothing in
  the statuses tells the two cooks apart.
- [States `03` to `05` map to unknown] → they keep the cook under way and done, and never raise
  an event, until a meat cook is recorded. A tracker started afresh on one starts no cook, so it
  raises no probe-lost event until a known state comes.

## Open Questions

- Whether a target changed after `06` sends the cook back to `02`, then `06` (a hypothesis,
  `docs/PROTOCOL.md` § 6, question 10): if it does, the rule raises a second target reached
  event, as the spec asks and `docs/UX.md` (E6) expects; if the charger stays in `06`, it raises
  none. A read-only recording of a target raised once `06` shows will tell.

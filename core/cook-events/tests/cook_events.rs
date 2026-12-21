//! The cook events on the test clock: one test per scenario of the `cook-events` spec. Synthetic
//! snapshots feed a link and the tracker for the edges; the recorded files are replayed through
//! the Thermomix Sensor driver at their own times.

#![expect(
    clippy::indexing_slicing,
    clippy::panic,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_cook_events::{CookEvent, CookEvents, CookSummary, PROBE_LOST_AFTER_MILLIS};
use rotisseur_driver::{Driver, Session};
use rotisseur_link::{LinkState, LinkTracker};
use rotisseur_model::{Channel, ChannelKind, CookState, CookStatus, Snapshot, Timestamp};
use rotisseur_testkit::{Event, OUT_OF_REACH, at_seconds, recording};
use rotisseur_thermomix_sensor::{ThermomixSensor, ThermomixSensorSession, characteristic};

const PROBE: &str = "thermomix-sensor";
const COOK: &str = "2026-12-16-tm7-cook.jsonl";

/// The time each scenario names T.
const T: Timestamp = Timestamp::from_millis(100_000);

/// The target of the synthetic cooks, in degrees Celsius.
const TARGET: f32 = 65.0;

/// The probe's count from the start of cooking, in the synthetic statuses that carry one.
const ELAPSED_SECONDS: u32 = 1700;

fn at(seconds_after_t: u64) -> Timestamp {
    T.plus_millis(seconds_after_t * 1000)
}

/// A status in `state`, with the target and the probe's count when the state carries them.
fn status(state: CookState) -> CookStatus {
    let (target_celsius, elapsed_cooking_seconds) = match state {
        CookState::Idle => (None, None),
        CookState::TargetSet => (Some(TARGET), None),
        _ => (Some(TARGET), Some(ELAPSED_SECONDS)),
    };
    CookStatus { state, target_celsius, remaining_seconds: None, elapsed_cooking_seconds }
}

/// One probe followed by a client on the test clock: a connection open from the start, the
/// snapshot its session holds, the link and the cook events fed after each frame.
#[derive(Debug)]
struct Probe {
    snapshot: Snapshot,
    link: LinkTracker,
    events: CookEvents,
}

impl Probe {
    /// A tracker started afresh, on a connection opened at `opened`.
    fn connected(opened: Timestamp) -> Self {
        let mut link = LinkTracker::new(&ThermomixSensor);
        link.on_connected(opened);
        Self { snapshot: Snapshot::default(), link, events: CookEvents::new() }
    }

    /// A frame at `now` reports the cook in `state`, and brings the core at `core` if given, a
    /// reading measured by the probe. Returns the events raised.
    fn frame(&mut self, now: Timestamp, state: CookState, core: Option<f32>) -> Vec<CookEvent> {
        if let Some(celsius) = core {
            self.snapshot.channels.set(Channel {
                kind: ChannelKind::Core,
                celsius,
                measured_by_probe: true,
                received_at: now,
            });
        }
        self.snapshot.cook = Some(status(state));
        self.link.update(&self.snapshot);
        self.events.on_snapshot(&self.snapshot, now, &self.link).collect()
    }

    /// The probe is heard at `now`: the cook in `state`, the core at `core`.
    fn heard(&mut self, now: Timestamp, state: CookState, core: f32) -> Vec<CookEvent> {
        self.frame(now, state, Some(core))
    }

    /// A frame at `now` reports the cook in `state`, with no new reading from the probe.
    fn unheard(&mut self, now: Timestamp, state: CookState) -> Vec<CookEvent> {
        self.frame(now, state, None)
    }

    /// The client's timer at `now`.
    fn tick(&mut self, now: Timestamp) -> Vec<CookEvent> {
        self.events.tick(now, &self.link).collect()
    }
}

/// A cook seen cooking at T, then reaching its target at T + 1 s, which raised its event.
fn target_reached_at_t() -> Probe {
    let mut probe = Probe::connected(at(0));
    assert_eq!(probe.heard(at(0), CookState::Cooking, 60.0), []);
    assert_eq!(probe.heard(at(1), CookState::TargetReached, 65.1), [CookEvent::TargetReached]);
    probe
}

/// The summary of the one cook-ended event among `events`.
fn summary(events: &[CookEvent]) -> CookSummary {
    match events {
        [CookEvent::CookEnded(summary)] => *summary,
        _ => panic!("one cook-ended event expected, got {events:?}"),
    }
}

#[test]
fn called_again() {
    let mut probe = target_reached_at_t();
    let snapshot = probe.snapshot;
    assert_eq!(probe.events.on_snapshot(&snapshot, at(1), &probe.link).count(), 0);
    assert_eq!(probe.tick(at(1)), []);
}

#[test]
fn restart_after_the_target() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(at(0), CookState::TargetReached, 66.0), [CookEvent::TargetReached]);
    for second in 1..=30 {
        assert_eq!(
            probe.heard(at(second), CookState::TargetReached, 66.0),
            [],
            "at T + {second} s"
        );
    }
}

#[test]
fn unknown_state_after_the_target() {
    let mut probe = target_reached_at_t();
    assert_eq!(probe.heard(at(2), CookState::Unknown { raw: 3 }, 65.5), []);
    assert_eq!(probe.heard(at(3), CookState::TargetReached, 65.4), []);
}

#[test]
fn back_to_cooking_after_the_target() {
    let mut probe = target_reached_at_t();
    assert_eq!(probe.heard(at(2), CookState::Cooking, 63.0), []);
    assert_eq!(probe.heard(at(3), CookState::TargetReached, 65.2), [CookEvent::TargetReached]);
}

#[test]
fn probe_unheard_during_cooking() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(T, CookState::Cooking, 50.0), []);
    assert_eq!(PROBE_LOST_AFTER_MILLIS, 60_000);
    assert_eq!(probe.tick(at(60)), []);
    assert_eq!(probe.tick(at(61)), [CookEvent::ProbeLost]);
    assert_eq!(probe.tick(at(120)), []);
}

#[test]
fn silent_on_an_open_connection() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(T, CookState::Cooking, 50.0), []);
    for second in 1..=60 {
        assert_eq!(probe.unheard(at(second), CookState::Cooking), [], "at T + {second} s");
    }
    assert!(matches!(probe.link.state(at(61)), LinkState::Silent { .. }));
    assert_eq!(probe.unheard(at(61), CookState::Cooking), [CookEvent::ProbeLost]);
}

#[test]
fn probe_never_heard() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.unheard(T, CookState::Cooking), []);
    assert_eq!(probe.link.last_heard(), None);
    assert_eq!(probe.tick(at(60)), []);
    assert_eq!(probe.tick(at(61)), [CookEvent::ProbeLost]);
}

#[test]
fn probe_docked() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(T, CookState::Cooking, 50.0), []);
    probe.snapshot.docked = Some(true);
    assert_eq!(probe.unheard(at(1), CookState::Cooking), []);
    assert_eq!(probe.link.state(at(120)), LinkState::Docked);
    assert_eq!(probe.tick(at(120)), []);
}

#[test]
fn probe_heard_again() {
    let mut probe = Probe::connected(at(0));
    assert_eq!(probe.heard(at(0), CookState::Cooking, 50.0), []);
    // Lost at L = T + 61 s; heard again at L + 30 s.
    assert_eq!(probe.tick(at(61)), [CookEvent::ProbeLost]);
    assert_eq!(probe.heard(at(91), CookState::Cooking, 52.0), [CookEvent::ProbeFound]);
    assert_eq!(probe.tick(at(92)), []);
    assert_eq!(probe.tick(at(151)), []);
    assert_eq!(probe.tick(at(152)), [CookEvent::ProbeLost]);
}

#[test]
fn target_set_then_cleared() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(at(0), CookState::TargetSet, 20.0), []);
    assert_eq!(probe.heard(at(1), CookState::Idle, 20.0), []);
}

#[test]
fn ended_then_idle() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(at(0), CookState::Cooking, 50.0), []);
    let ended = probe.heard(at(1), CookState::Ended, 51.0);
    assert_eq!(summary(&ended).peak_core_celsius, Some(51.0));
    assert_eq!(probe.heard(at(2), CookState::Idle, 40.0), []);
}

#[test]
fn cook_stopped_before_the_target() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(at(0), CookState::TargetSet, 20.0), []);
    for (second, core) in [(1, 40.0), (2, 52.0), (3, 50.0)] {
        assert_eq!(probe.heard(at(second), CookState::Cooking, core), []);
    }
    // The idle status reports no target.
    let ended = probe.heard(at(4), CookState::Idle, 45.0);
    assert_eq!(
        summary(&ended),
        CookSummary {
            target_celsius: Some(TARGET),
            target_reached: false,
            time_to_target_seconds: None,
            peak_core_celsius: Some(52.0),
        }
    );
}

#[test]
fn restart_after_the_target_then_the_end() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(at(0), CookState::TargetReached, 66.0), [CookEvent::TargetReached]);
    let ended = probe.heard(at(1), CookState::Idle, 60.0);
    assert_eq!(
        summary(&ended),
        CookSummary {
            target_celsius: Some(TARGET),
            target_reached: true,
            time_to_target_seconds: None,
            peak_core_celsius: Some(66.0),
        }
    );
}

/// What a replay saw at one frame: when it came, the cook state and the core the session reported
/// after it, and the events the tracker raised.
#[derive(Debug)]
struct Step {
    at: Timestamp,
    state: Option<CookState>,
    core: Option<f32>,
    events: Vec<CookEvent>,
}

/// Replays a recording through the Thermomix Sensor driver, as a client does: a connection opens
/// at the first frame and at the first frame after each disconnection, the link takes the
/// session's snapshot after each frame, then the cook events. With `tick_every_second`, the
/// client's timer also calls the tracker at every whole second of the test clock, from the first
/// frame to the last. Returns one step per frame, and the events the timer raised with their
/// times.
fn replay(
    (probe, file): (&str, &str),
    tick_every_second: bool,
) -> (Vec<Step>, Vec<(Timestamp, CookEvent)>) {
    let mut link = LinkTracker::new(&ThermomixSensor);
    let mut events = CookEvents::new();
    let mut session = None;
    let mut steps = Vec::new();
    let mut ticked = Vec::new();
    let mut next_tick = None;
    for event in recording(probe, file) {
        let now = match &event {
            Event::Frame(frame) => frame.at(),
            Event::Disconnected { t } => at_seconds(*t),
        };
        if tick_every_second {
            let mut tick =
                next_tick.unwrap_or_else(|| Timestamp::from_millis(now.millis() / 1000 * 1000));
            while tick <= now {
                ticked.extend(events.tick(tick, &link).map(|event| (tick, event)));
                tick = tick.plus_millis(1000);
            }
            next_tick = Some(tick);
        }
        match event {
            Event::Frame(frame) => {
                let session = session.get_or_insert_with(|| {
                    link.on_connected(now);
                    ThermomixSensor.open_session()
                });
                let uuid = characteristic::named(&frame.characteristic)
                    .unwrap_or_else(|| panic!("unknown characteristic {}", frame.characteristic));
                // A damaged frame changes nothing, as on a client.
                let _ = session.on_frame(uuid, &frame.value, now);
                let snapshot = session.snapshot();
                link.update(snapshot);
                steps.push(Step {
                    at: now,
                    state: snapshot.cook.map(|cook| cook.state),
                    core: snapshot.channels.get(ChannelKind::Core).map(|core| core.celsius),
                    events: events.on_snapshot(snapshot, now, &link).collect(),
                });
            }
            Event::Disconnected { .. } => {
                let mut ended: ThermomixSensorSession =
                    session.take().unwrap_or_else(|| panic!("no connection open"));
                link.on_disconnected(ended.on_disconnected(now));
            }
        }
    }
    (steps, ticked)
}

/// The recorded cook's steps, and the index of its first in the target reached state and of the
/// idle one that follows.
fn recorded_cook() -> (Vec<Step>, usize, usize) {
    let (steps, ticked) = replay((PROBE, COOK), false);
    assert_eq!(ticked, []);
    let first_reached =
        steps.iter().position(|step| step.state == Some(CookState::TargetReached)).unwrap();
    let idle = first_reached
        + steps
            .iter()
            .skip(first_reached)
            .position(|step| step.state == Some(CookState::Idle))
            .unwrap();
    (steps, first_reached, idle)
}

#[test]
fn recorded_cook_reaching_its_target() {
    let (steps, first_reached, _) = recorded_cook();
    let raised: Vec<usize> = steps
        .iter()
        .enumerate()
        .filter(|(_, step)| step.events.contains(&CookEvent::TargetReached))
        .map(|(index, _)| index)
        .collect();
    assert_eq!(raised, [first_reached], "raised at {:?}", steps[first_reached].at);
}

#[test]
fn recorded_cook_ended() {
    let (steps, _, idle) = recorded_cook();
    let raised: Vec<usize> = steps
        .iter()
        .enumerate()
        .filter(|(_, step)| step.events.iter().any(|e| matches!(e, CookEvent::CookEnded(_))))
        .map(|(index, _)| index)
        .collect();
    assert_eq!(raised, [idle]);
}

#[test]
fn recorded_cook_summary() {
    let (steps, _, idle) = recorded_cook();
    let summary = summary(&steps[idle].events);
    assert_eq!(summary.target_celsius, Some(65.0));
    assert!(summary.target_reached);
    // 26 min 34 s.
    assert_eq!(summary.time_to_target_seconds, Some(1594));
    // 69.8 °C, as the probe sends it in 32nds of a degree.
    assert_eq!(summary.peak_core_celsius, Some(69.8125));
    let last_core = steps[idle].core.unwrap();
    assert!(last_core < 69.8125, "last core {last_core}");
}

#[test]
fn probe_out_of_reach_without_a_cook() {
    let (steps, ticked) = replay(OUT_OF_REACH, true);
    assert!(steps.iter().all(|step| step.events.is_empty()), "{steps:?}");
    assert_eq!(ticked, []);
}

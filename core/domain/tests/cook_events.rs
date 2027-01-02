//! The cook events on the test clock: one test per scenario of the `cook-events` spec, and for the
//! edges its requirements name. Synthetic snapshots feed a link and the tracker for the edges; the
//! recorded files are replayed through the Thermomix Sensor driver at their own times.

#![expect(
    clippy::indexing_slicing,
    clippy::panic,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_domain::cook_events::{CookEvent, CookEvents, CookSummary};
use rotisseur_domain::driver::{Disconnection, Driver, Session};
use rotisseur_domain::link::{LinkState, LinkTracker};
use rotisseur_domain::model::{Channel, ChannelKind, CookState, CookStatus, Snapshot, Timestamp};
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

    /// A frame at `now` reports the cook in `cook`, and brings the core at `core` if given, a
    /// reading measured by the probe. Returns the events raised.
    fn frame(&mut self, now: Timestamp, cook: CookStatus, core: Option<f32>) -> Vec<CookEvent> {
        if let Some(celsius) = core {
            self.snapshot.channels.set(Channel {
                kind: ChannelKind::Core,
                celsius,
                measured_by_probe: true,
                received_at: now,
            });
        }
        self.snapshot.cook = Some(cook);
        self.link.update(&self.snapshot);
        self.events.on_snapshot(&self.snapshot, now, &self.link).collect()
    }

    /// The probe is heard at `now`: the cook in `state`, the core at `core`.
    fn heard(&mut self, now: Timestamp, state: CookState, core: f32) -> Vec<CookEvent> {
        self.frame(now, status(state), Some(core))
    }

    /// A frame at `now` reports the cook in `state`, with no new reading from the probe.
    fn unheard(&mut self, now: Timestamp, state: CookState) -> Vec<CookEvent> {
        self.frame(now, status(state), None)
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

/// Resting and ended follow the target without a second event, and so does the target reached
/// state after them, which starts no second cook.
#[test]
fn resting_and_ended_after_the_target() {
    let mut probe = target_reached_at_t();
    assert_eq!(probe.heard(at(2), CookState::Resting, 66.0), []);
    assert_eq!(probe.heard(at(3), CookState::TargetReached, 66.0), []);
    assert!(probe.events.cook_under_way());
    assert!(summary(&probe.heard(at(4), CookState::Ended, 64.0)).target_reached);
    assert_eq!(probe.heard(at(5), CookState::TargetReached, 64.0), []);
    assert!(!probe.events.cook_under_way());
    assert_eq!(probe.heard(at(6), CookState::Resting, 64.0), []);
    assert!(!probe.events.cook_under_way());
    assert_eq!(probe.heard(at(7), CookState::Idle, 40.0), []);
}

#[test]
fn back_to_cooking_after_the_target() {
    let mut probe = target_reached_at_t();
    assert_eq!(probe.heard(at(2), CookState::Cooking, 63.0), []);
    assert_eq!(probe.heard(at(3), CookState::TargetReached, 65.2), [CookEvent::TargetReached]);
}

/// A status in `state` with the probe's count at `seconds`.
fn counted(state: CookState, seconds: u32) -> CookStatus {
    CookStatus { elapsed_cooking_seconds: Some(seconds), ..status(state) }
}

/// The time to target is known at the target, cleared by cooking again, and the summary gives
/// the last one.
#[test]
fn back_to_cooking_after_the_target_then_the_end() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.frame(at(0), counted(CookState::Cooking, 1000), Some(60.0)), []);
    assert_eq!(probe.events.time_to_target_seconds(), None);
    let reached = probe.frame(at(1), counted(CookState::TargetReached, 1594), Some(65.1));
    assert_eq!(reached, [CookEvent::TargetReached]);
    assert_eq!(probe.events.time_to_target_seconds(), Some(1594));
    assert_eq!(probe.frame(at(2), counted(CookState::Cooking, 1700), Some(63.0)), []);
    assert_eq!(probe.events.time_to_target_seconds(), None);
    let reached = probe.frame(at(3), counted(CookState::TargetReached, 1900), Some(65.2));
    assert_eq!(reached, [CookEvent::TargetReached]);
    let ended = summary(&probe.heard(at(4), CookState::Idle, 60.0));
    assert!(ended.target_reached);
    assert_eq!(ended.time_to_target_seconds, Some(1900));
    assert_eq!(probe.events.time_to_target_seconds(), None);
}

/// A state not yet understood between cooking and the target may follow a target a gap hid: the
/// time to target stays unknown.
#[test]
fn unknown_state_before_the_target() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.frame(at(0), counted(CookState::Cooking, 1500), Some(60.0)), []);
    let unknown = counted(CookState::Unknown { raw: 4 }, 1560);
    assert_eq!(probe.frame(at(1), unknown, Some(63.0)), []);
    let reached = probe.frame(at(2), counted(CookState::TargetReached, 1620), Some(65.1));
    assert_eq!(reached, [CookEvent::TargetReached]);
    assert_eq!(probe.events.time_to_target_seconds(), None);
}

/// A core reading the session still holds from before cooking is not the cook's peak.
#[test]
fn core_received_before_cooking() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(at(0), CookState::TargetSet, 90.0), []);
    assert_eq!(probe.unheard(at(1), CookState::Cooking), []);
    assert_eq!(probe.heard(at(2), CookState::Cooking, 55.0), []);
    assert_eq!(probe.events.start_core_celsius(), Some(55.0));
    let ended = probe.heard(at(3), CookState::Idle, 50.0);
    assert_eq!(summary(&ended).peak_core_celsius, Some(55.0));
    assert_eq!(probe.events.start_core_celsius(), None);
}

/// After a restart, a cook already cooking is the cook a previous run followed: it keeps the start
/// core that run gave, not the core received now.
#[test]
fn start_core_restored_for_the_cook_carried_on() {
    let mut probe = Probe::connected(T);
    probe.events.restore_start_core_celsius(8.0);
    assert_eq!(probe.heard(at(0), CookState::Cooking, 40.0), []);
    assert_eq!(probe.events.start_core_celsius(), Some(8.0));
    assert_eq!(probe.heard(at(1), CookState::Idle, 41.0).len(), 1);
    assert_eq!(probe.heard(at(2), CookState::TargetSet, 12.0), []);
    assert_eq!(probe.heard(at(3), CookState::Cooking, 13.0), []);
    assert_eq!(probe.events.start_core_celsius(), Some(13.0), "a later cook starts afresh");
}

/// A cook first reported set, after a restart, is a new cook: the restored start core is not its.
#[test]
fn start_core_restored_not_for_a_new_cook() {
    let mut probe = Probe::connected(T);
    probe.events.restore_start_core_celsius(8.0);
    assert_eq!(probe.heard(at(0), CookState::TargetSet, 20.0), []);
    assert_eq!(probe.heard(at(1), CookState::Cooking, 21.0), []);
    assert_eq!(probe.events.start_core_celsius(), Some(21.0));
}

#[test]
fn probe_unheard_during_cooking() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(T, CookState::Cooking, 50.0), []);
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

/// Heard long before the cook began, the probe is not lost at once: the silence counts from the
/// first snapshot that reported the cook.
#[test]
fn probe_heard_before_the_cook() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(T, CookState::Idle, 20.0), []);
    assert_eq!(probe.unheard(at(300), CookState::TargetSet), []);
    assert_eq!(probe.tick(at(360)), []);
    assert_eq!(probe.tick(at(361)), [CookEvent::ProbeLost]);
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
fn cook_reported_before_any_connection() {
    let mut probe = Probe {
        snapshot: Snapshot::default(),
        link: LinkTracker::new(&ThermomixSensor),
        events: CookEvents::new(),
    };
    assert_eq!(probe.unheard(at(0), CookState::Cooking), []);
    assert_eq!(probe.tick(at(61)), []);
    assert_eq!(probe.tick(at(600)), []);
}

#[test]
fn probe_docked() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(T, CookState::Cooking, 50.0), []);
    probe.snapshot.docked = Some(true);
    assert_eq!(probe.unheard(at(1), CookState::Cooking), []);
    // Docked on a connection still open past the 60 s, then once the charger has closed it.
    assert_eq!(probe.tick(at(61)), []);
    probe.link.on_disconnected(Disconnection::ProbeDocked);
    assert_eq!(probe.link.state(at(120)), LinkState::Docked);
    assert_eq!(probe.tick(at(120)), []);
}

/// Taken out of its charger during the cook, the probe stays silent on its new connection: its
/// silence counts from D = T + 109 s, the last time the link was found docked. Until the new
/// connection brings a reading or turns silent, the link still reports how the last one ended.
#[test]
fn probe_taken_out_of_its_charger() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(T, CookState::Cooking, 50.0), []);
    probe.snapshot.docked = Some(true);
    assert_eq!(probe.unheard(at(1), CookState::Cooking), []);
    probe.link.on_disconnected(Disconnection::ProbeDocked);
    probe.link.on_connected(at(100));
    probe.snapshot = Snapshot::default();
    assert_eq!(probe.link.state(at(100)), LinkState::Docked);
    assert_eq!(probe.unheard(at(100), CookState::Cooking), []);
    assert_eq!(probe.tick(at(105)), []);
    assert_eq!(probe.tick(at(109)), []);
    assert!(matches!(probe.link.state(at(110)), LinkState::Silent { .. }));
    assert_eq!(probe.tick(at(110)), []);
    assert_eq!(probe.tick(at(169)), []);
    assert_eq!(probe.tick(at(170)), [CookEvent::ProbeLost]);
}

#[test]
fn probe_docked_after_the_loss() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(T, CookState::Cooking, 50.0), []);
    assert_eq!(probe.tick(at(61)), [CookEvent::ProbeLost]);
    probe.link.on_disconnected(Disconnection::ProbeDocked);
    assert_eq!(probe.link.last_heard(), Some(T));
    assert_eq!(probe.link.state(at(70)), LinkState::Docked);
    assert_eq!(probe.tick(at(70)), [CookEvent::ProbeFound]);
    assert_eq!(probe.tick(at(200)), []);
}

/// The cook ends while its probe is lost: the alert is withdrawn with it, and the next cook's
/// silence counts from its own start.
#[test]
fn cook_ended_during_the_loss() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(T, CookState::Cooking, 50.0), []);
    assert_eq!(probe.tick(at(61)), [CookEvent::ProbeLost]);
    let events = probe.unheard(at(70), CookState::Idle);
    assert!(matches!(events[..], [CookEvent::ProbeFound, CookEvent::CookEnded(_)]), "{events:?}");
    assert_eq!(probe.unheard(at(80), CookState::TargetSet), []);
    assert_eq!(probe.tick(at(140)), []);
    assert_eq!(probe.tick(at(141)), [CookEvent::ProbeLost]);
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

/// The connection drops during the cook: the probe is lost between connections, and found again
/// at the first reading of the next one, not at the status its setup brings.
#[test]
fn probe_lost_between_connections() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(T, CookState::Cooking, 50.0), []);
    probe.link.on_disconnected(Disconnection::Lost);
    assert_eq!(probe.tick(at(60)), []);
    assert_eq!(probe.tick(at(61)), [CookEvent::ProbeLost]);
    probe.link.on_connected(at(90));
    probe.snapshot = Snapshot::default();
    assert_eq!(probe.unheard(at(90), CookState::Cooking), []);
    assert_eq!(probe.heard(at(91), CookState::Cooking, 52.0), [CookEvent::ProbeFound]);
}

/// One call that raises two events hands them out in the order `on_snapshot` names.
#[test]
fn events_of_one_call_in_order() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(T, CookState::Cooking, 60.0), []);
    assert_eq!(probe.tick(at(61)), [CookEvent::ProbeLost]);
    assert_eq!(
        probe.heard(at(62), CookState::TargetReached, 65.1),
        [CookEvent::ProbeFound, CookEvent::TargetReached]
    );
}

/// A connection gap spans the target: the first status after it, read from the setup, carries no
/// count, and the time to target comes from the next one.
#[test]
fn reconnection_across_the_target() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.frame(T, counted(CookState::Cooking, 1000), Some(60.0)), []);
    probe.link.on_disconnected(Disconnection::Lost);
    probe.link.on_connected(at(30));
    probe.snapshot = Snapshot::default();
    let from_setup =
        CookStatus { elapsed_cooking_seconds: None, ..status(CookState::TargetReached) };
    assert_eq!(probe.frame(at(30), from_setup, None), [CookEvent::TargetReached]);
    assert_eq!(probe.events.time_to_target_seconds(), None);
    assert_eq!(probe.frame(at(31), counted(CookState::TargetReached, 1031), Some(66.0)), []);
    assert_eq!(probe.events.time_to_target_seconds(), Some(1031));
    let ended = probe.heard(at(32), CookState::Idle, 60.0);
    assert_eq!(summary(&ended).time_to_target_seconds, Some(1031));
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

/// A cook ended before its target: a target reached state after it raises nothing, and a cook
/// taken up again after it is a new one.
#[test]
fn ended_before_the_target_then_a_new_cook() {
    let mut probe = Probe::connected(T);
    assert_eq!(probe.heard(at(0), CookState::Cooking, 50.0), []);
    assert!(!summary(&probe.heard(at(1), CookState::Ended, 51.0)).target_reached);
    assert_eq!(probe.heard(at(2), CookState::TargetReached, 51.0), []);
    assert_eq!(probe.heard(at(3), CookState::Cooking, 52.0), []);
    assert_eq!(probe.heard(at(4), CookState::TargetReached, 65.1), [CookEvent::TargetReached]);
    let ended = probe.heard(at(5), CookState::Idle, 60.0);
    assert_eq!(summary(&ended).peak_core_celsius, Some(65.1));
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
/// after it, the events the tracker raised, and the time to target it gave then.
#[derive(Debug)]
struct Step {
    at: Timestamp,
    state: Option<CookState>,
    core: Option<f32>,
    events: Vec<CookEvent>,
    time_to_target_seconds: Option<u32>,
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
                    time_to_target_seconds: events.time_to_target_seconds(),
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

/// The recorded cook's steps, the client's timer called every second, and the index of its first
/// in the target reached state and of the idle one that follows. Only those two raise events.
fn recorded_cook() -> (Vec<Step>, usize, usize) {
    let (steps, ticked) = replay((PROBE, COOK), true);
    assert_eq!(ticked, []);
    let first_reached =
        steps.iter().position(|step| step.state == Some(CookState::TargetReached)).unwrap();
    let idle = first_reached
        + steps
            .iter()
            .skip(first_reached)
            .position(|step| step.state == Some(CookState::Idle))
            .unwrap();
    let raised: Vec<usize> = steps
        .iter()
        .enumerate()
        .filter(|(_, step)| !step.events.is_empty())
        .map(|(index, _)| index)
        .collect();
    assert_eq!(raised, [first_reached, idle], "{steps:?}");
    (steps, first_reached, idle)
}

#[test]
fn recorded_cook_reaching_its_target() {
    let (steps, first_reached, _) = recorded_cook();
    assert_eq!(
        steps[first_reached].events,
        [CookEvent::TargetReached],
        "at {:?}",
        steps[first_reached].at
    );
}

/// The time to target, known at the first frame in the target reached state: 26 min 34 s.
#[test]
fn recorded_time_to_target_at_the_target() {
    let (steps, first_reached, _) = recorded_cook();
    assert_eq!(steps[first_reached - 1].time_to_target_seconds, None);
    assert_eq!(steps[first_reached].time_to_target_seconds, Some(1594));
}

#[test]
fn recorded_cook_ended() {
    let (steps, _, idle) = recorded_cook();
    assert!(matches!(steps[idle].events[..], [CookEvent::CookEnded(_)]), "{:?}", steps[idle]);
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

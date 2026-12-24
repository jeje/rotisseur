//! The `core-bindings` scenario "Recorded cook through the bindings": a probe monitor gives what
//! the core's session, link, cook progress and cook events give, fed in the order the core asks
//! for, on every recording, with the client's timer called every second. Then the scenarios of
//! "Frame problem through the probe monitor".

#![expect(
    clippy::panic,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use core::fmt::Debug;

use rotisseur_core::cook_events::{self, CookEvents};
use rotisseur_core::cook_progress::{self, CookProgress};
use rotisseur_core::driver::{Driver, Session, Uuid};
use rotisseur_core::frame_problems::FrameHealth;
use rotisseur_core::link::{self, LinkTracker};
use rotisseur_core::model::{Snapshot, Timestamp};
use rotisseur_core::{AnyDriver, AnySession, DRIVERS, thermomix_sensor, thermopro_tp904};
use rotisseur_testkit::{Event, at_seconds, frames, recording, recording_fixtures};
use rotisseur_uniffi::{
    BindingError, CookEvent, FrameContent, FrameError, FrameProblem, FrameProblemKind, LinkState,
    ProbeMonitor, RemainingTime,
};

const SENSOR: &str = "thermomix-sensor";
const COOK: &str = "2026-12-16-tm7-cook.jsonl";
const STATUS: &str = "EstimatorCookStatus";

/// Whether a value of the core and its mirror print alike: both name their variants alike.
fn same_name(core: &impl Debug, bound: &impl Debug) -> bool {
    format!("{core:?}") == format!("{bound:?}")
}

// The comparisons below read the core's values without the bindings' conversions, so that a
// conversion that swaps or drops a value fails them.

fn same_state(core: link::LinkState, bound: LinkState) -> bool {
    match (core, bound) {
        (link::LinkState::Silent { since }, LinkState::Silent { since_millis }) => {
            since.millis() == since_millis
        }
        (link::LinkState::Silent { .. }, _) | (_, LinkState::Silent { .. }) => false,
        _ => same_name(&core, &bound),
    }
}

fn same_remaining(core: cook_progress::RemainingTime, bound: RemainingTime) -> bool {
    use cook_progress::RemainingTime as Core;
    match (core, bound) {
        (Core::Inactive, RemainingTime::Inactive) | (Core::Done, RemainingTime::Done) => true,
        (
            Core::Estimating { elapsed_cooking_seconds: core },
            RemainingTime::Estimating { elapsed_cooking_seconds: bound },
        ) => core == bound,
        (Core::Approximate { minutes: core }, RemainingTime::Approximate { minutes: bound }) => {
            core == bound
        }
        (
            Core::Precise { remaining_seconds, ends_at },
            RemainingTime::Precise { remaining_seconds: seconds, ends_at_millis },
        ) => remaining_seconds == seconds && ends_at.millis() == ends_at_millis,
        _ => false,
    }
}

fn same_event(core: &cook_events::CookEvent, bound: &CookEvent) -> bool {
    use cook_events::CookEvent as Core;
    match (core, bound) {
        (Core::TargetReached, CookEvent::TargetReached)
        | (Core::ProbeLost, CookEvent::ProbeLost)
        | (Core::ProbeFound, CookEvent::ProbeFound) => true,
        (Core::CookEnded(core), CookEvent::CookEnded { summary }) => {
            let cook_events::CookSummary {
                target_celsius,
                target_reached,
                time_to_target_seconds,
                peak_core_celsius,
            } = *core;
            target_celsius.map(f32::to_bits) == summary.target_celsius.map(f32::to_bits)
                && target_reached == summary.target_reached
                && time_to_target_seconds == summary.time_to_target_seconds
                && peak_core_celsius.map(f32::to_bits)
                    == summary.peak_core_celsius.map(f32::to_bits)
        }
        _ => false,
    }
}

fn characteristic(probe: &str, name: &str) -> Uuid {
    let uuid = match probe {
        SENSOR => thermomix_sensor::characteristic::named(name),
        "thermopro-tp904" => thermopro_tp904::characteristic::named(name),
        _ => None,
    };
    uuid.unwrap_or_else(|| panic!("{probe}: no characteristic {name} known here"))
}

fn core_driver(probe: &str) -> &'static AnyDriver {
    DRIVERS
        .iter()
        .find(|driver| driver.key() == probe)
        .unwrap_or_else(|| panic!("{probe}: a recording of a probe without a driver"))
}

/// The core's pieces, fed as the core's documentation asks: a session per connection, the frame
/// health with each result, the link after each frame, the cook progress with each status, the
/// cook events last.
struct Core {
    driver: AnyDriver,
    session: Option<AnySession>,
    snapshot: Snapshot,
    link: LinkTracker,
    progress: CookProgress,
    events: CookEvents,
    health: FrameHealth,
}

impl Core {
    fn new(driver: AnyDriver) -> Self {
        Self {
            driver,
            session: None,
            snapshot: Snapshot::default(),
            link: LinkTracker::new(&driver),
            progress: CookProgress::new(),
            events: CookEvents::new(),
            health: FrameHealth::new(),
        }
    }

    fn frame(
        &mut self,
        uuid: Uuid,
        value: &[u8],
        now: Timestamp,
    ) -> Option<Vec<cook_events::CookEvent>> {
        let session = self.session.get_or_insert_with(|| {
            self.link.on_connected(now);
            self.driver.open_session()
        });
        let result = session.on_frame(uuid, value, now);
        self.health.record(self.driver.frame_content(uuid), &result);
        result.ok()?;
        self.snapshot = *session.snapshot();
        self.link.update(&self.snapshot);
        if let Some(status) = &self.snapshot.cook {
            self.progress.update(status, now);
        }
        Some(self.events.on_snapshot(&self.snapshot, now, &self.link).collect())
    }
}

/// Feeds the recording `file` of `probe` to the core and to a probe monitor, calling the timer
/// of both every second, and checks after each step that both say the same. Returns the events
/// the probe monitor raised.
fn replay(probe: &str, file: &str) -> Vec<CookEvent> {
    let mut core = Core::new(*core_driver(probe));
    let bound = ProbeMonitor::new(probe.to_owned()).unwrap();
    let mut raised = Vec::new();
    let mut next_tick: Option<Timestamp> = None;
    for (index, event) in recording(probe, file).into_iter().enumerate() {
        let line = format!("{probe}/{file}:{}", index + 1);
        let now = match &event {
            Event::Frame(frame) => frame.at(),
            Event::Disconnected { t } => at_seconds(*t),
        };
        let mut tick =
            next_tick.unwrap_or_else(|| Timestamp::from_millis(now.millis() / 1000 * 1000));
        while tick <= now {
            let expected: Vec<_> = core.events.tick(tick, &core.link).collect();
            let events = bound.tick(tick.millis());
            check(&line, &core, &bound, tick, &expected, &events);
            raised.extend(events);
            tick = tick.plus_millis(1000);
        }
        next_tick = Some(tick);
        match event {
            Event::Frame(frame) => {
                let uuid = characteristic(probe, &frame.characteristic);
                let expected = core.frame(uuid, &frame.value, now);
                let events = bound.on_frame(uuid, frame.value, now.millis());
                assert_eq!(expected.is_some(), events.is_ok(), "{line}: {events:?}");
                let events = events.unwrap_or_default();
                check(&line, &core, &bound, now, &expected.unwrap_or_default(), &events);
                raised.extend(events);
            }
            Event::Disconnected { .. } => {
                let expected = core.session.take().unwrap().on_disconnected(now);
                core.link.on_disconnected(expected);
                let disconnection = bound.on_disconnected(now.millis()).unwrap();
                assert!(same_name(&expected, &disconnection), "{line}: {disconnection:?}");
                check(&line, &core, &bound, now, &[], &[]);
            }
        }
    }
    raised
}

fn check(
    line: &str,
    core: &Core,
    bound: &ProbeMonitor,
    now: Timestamp,
    expected: &[cook_events::CookEvent],
    events: &[CookEvent],
) {
    assert!(
        expected.len() == events.len()
            && expected.iter().zip(events).all(|(c, b)| same_event(c, b)),
        "{line}: {events:?}, the core says {expected:?}"
    );
    assert_eq!(bound.snapshot(), rotisseur_uniffi::Snapshot::from(&core.snapshot), "{line}");
    let state = bound.link_state(now.millis());
    assert!(same_state(core.link.state(now), state), "{line}: {state:?}");
    assert_eq!(bound.last_heard_millis(), core.link.last_heard().map(Timestamp::millis), "{line}");
    let remaining = bound.remaining_time(now.millis());
    assert!(same_remaining(core.progress.remaining_time(now), remaining), "{line}: {remaining:?}");
    assert_eq!(bound.time_to_target_seconds(), core.events.time_to_target_seconds(), "{line}");
    assert_eq!(
        bound.start_core_celsius().map(f32::to_bits),
        core.events.start_core_celsius().map(f32::to_bits),
        "{line}"
    );
    assert_eq!(
        bound.frame_problem().map(|problem| problem.text),
        core.health.problem().map(|problem| problem.to_string()),
        "{line}"
    );
}

#[test]
fn recorded_cook_through_the_bindings() {
    let events = replay(SENSOR, COOK);
    assert!(events.contains(&CookEvent::TargetReached), "{events:?}");
    assert!(events.iter().any(|event| matches!(event, CookEvent::CookEnded { .. })), "{events:?}");
}

#[test]
fn every_recording_through_the_bindings() {
    let mut states = Vec::new();
    for (probe, file) in &recording_fixtures() {
        replay(probe, file);
        let monitor = ProbeMonitor::new(probe.clone()).unwrap();
        for event in recording(probe, file) {
            if let Event::Frame(frame) = event {
                let at = frame.at().millis();
                let uuid = characteristic(probe, &frame.characteristic);
                let _ = monitor.on_frame(uuid, frame.value, at);
                states.push(monitor.link_state(at));
            }
        }
    }
    assert!(states.contains(&LinkState::Connected), "no recording heard the probe");
}

#[test]
fn remaining_time_on_the_recorded_cook() {
    let monitor = ProbeMonitor::new(SENSOR.to_owned()).unwrap();
    let mut precise = false;
    for event in recording(SENSOR, COOK) {
        if let Event::Frame(frame) = event {
            let at = frame.at().millis();
            let uuid = characteristic(SENSOR, &frame.characteristic);
            let _ = monitor.on_frame(uuid, frame.value, at);
            if let RemainingTime::Precise { remaining_seconds, ends_at_millis } =
                monitor.remaining_time(at)
            {
                assert_eq!(ends_at_millis, at + u64::from(remaining_seconds) * 1000);
                precise = true;
            }
        }
    }
    assert!(precise, "the recorded cook never showed a precise remaining time");
}

#[test]
fn unknown_driver_key() {
    let error = ProbeMonitor::new("no-such-probe".to_owned()).unwrap_err();
    assert_eq!(error, BindingError::UnknownDriver { key: "no-such-probe".to_owned() });
}

#[test]
fn disconnected_without_a_connection() {
    let monitor = ProbeMonitor::new(SENSOR.to_owned()).unwrap();
    assert_eq!(monitor.on_disconnected(1000), None);
    assert_eq!(monitor.link_state(1000), LinkState::Waiting);
}

#[test]
fn cut_frames_through_the_bindings() {
    let monitor = ProbeMonitor::new(SENSOR.to_owned()).unwrap();
    let uuid = characteristic(SENSOR, STATUS);
    for (i, frame) in frames(SENSOR, COOK, STATUS).iter().take(3).enumerate() {
        assert_eq!(monitor.frame_problem(), None, "before cut frame {}", i + 1);
        let cut = frame.value.get(..20).unwrap().to_vec();
        let error = monitor.on_frame(uuid, cut, frame.at().millis()).unwrap_err();
        assert_eq!(error, FrameError::WrongLength { expected: 31, actual: 20 });
    }
    assert_eq!(
        monitor.frame_problem(),
        Some(FrameProblem {
            code: "F1".to_owned(),
            kind: FrameProblemKind::WrongLength,
            content: FrameContent::CookStatus,
            rejected_in_a_row: 3,
            text: "F1 · status · 3".to_owned(),
        })
    );
}

#[test]
fn no_problem_through_the_bindings() {
    for (probe, file) in &recording_fixtures() {
        let monitor = ProbeMonitor::new(probe.clone()).unwrap();
        for event in recording(probe, file) {
            if let Event::Frame(frame) = event {
                let uuid = characteristic(probe, &frame.characteristic);
                let (at, t) = (frame.at().millis(), frame.t);
                let _ = monitor.on_frame(uuid, frame.value, at);
                assert_eq!(monitor.frame_problem(), None, "{probe}/{file} at {t}");
            }
        }
    }
}

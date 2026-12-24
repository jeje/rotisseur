//! The link state on the test clock, fed by the Thermomix Sensor driver: one test per scenario of
//! the `link-state` spec. Recorded frames are replayed at chosen times, or whole recordings at
//! their own; the threshold is the driver's.

#![expect(
    clippy::indexing_slicing,
    clippy::panic,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_domain::driver::{Disconnection, Driver, FrameError, Session};
use rotisseur_domain::link::{LinkState, LinkTracker};
use rotisseur_domain::model::{Snapshot, Timestamp};
use rotisseur_testkit::{
    Event, Frame, OUT_OF_REACH, at_seconds, frames, recording, recording_fixtures,
    recordings_within_reach,
};
use rotisseur_thermomix_sensor::{ThermomixSensor, ThermomixSensorSession, characteristic};

const PROBE: &str = "thermomix-sensor";
const DESK: &str = "2026-12-16-desk.jsonl";
const COOK: &str = "2026-12-16-tm7-cook.jsonl";

/// The time each scenario names T.
const T: Timestamp = Timestamp::from_millis(100_000);

fn threshold() -> u64 {
    ThermomixSensor.silent_after_millis()
}

/// The Thermomix Sensor's recordings among `recordings`: those of other probes go through their own
/// driver, which these tests do not open.
fn sensor_recordings(recordings: Vec<(String, String)>) -> Vec<(String, String)> {
    recordings.into_iter().filter(|(probe, _)| probe == PROBE).collect()
}

/// A link followed by a client: one session per connection, and the tracker fed after each frame.
#[derive(Debug)]
struct Link {
    tracker: LinkTracker,
    session: Option<ThermomixSensorSession>,
}

impl Link {
    fn new() -> Self {
        Self { tracker: LinkTracker::new(&ThermomixSensor), session: None }
    }

    fn connect(&mut self, at: Timestamp) {
        assert!(self.session.is_none(), "a connection is already open");
        self.session = Some(ThermomixSensor.open_session());
        self.tracker.on_connected(at);
    }

    fn receive(&mut self, frame: &Frame, at: Timestamp) -> Result<(), FrameError> {
        let session = self.session.as_mut().unwrap_or_else(|| panic!("no connection open"));
        let uuid = characteristic::named(&frame.characteristic)
            .unwrap_or_else(|| panic!("unknown characteristic {}", frame.characteristic));
        let result = session.on_frame(uuid, &frame.value, at);
        self.tracker.update(session.snapshot());
        result
    }

    fn disconnect(&mut self, at: Timestamp) {
        let mut session = self.session.take().unwrap_or_else(|| panic!("no connection open"));
        let disconnection = session.on_disconnected(at);
        self.tracker.on_disconnected(disconnection);
    }

    fn state(&self, now: Timestamp) -> LinkState {
        self.tracker.state(now)
    }

    fn last_heard(&self) -> Option<Timestamp> {
        self.tracker.last_heard()
    }

    /// The open connection's snapshot.
    fn snapshot(&self) -> Option<&Snapshot> {
        self.session.as_ref().map(ThermomixSensorSession::snapshot)
    }
}

/// Replays a recording into a link, until `until` if given. A connection opens at the first frame,
/// and at the first frame after each disconnection. `ask` gets the link and a time: just before and
/// just after each event, and at each of `also_at`, sorted, with the events before it received.
fn replay(
    probe: &str,
    file: &str,
    until: Option<Timestamp>,
    also_at: &[Timestamp],
    mut ask: impl FnMut(&Link, Timestamp),
) -> Link {
    assert_eq!(probe, PROBE, "{file}: replay it through its own driver");
    let mut link = Link::new();
    let mut also_at = also_at.iter().copied().peekable();
    for event in recording(probe, file) {
        let at = match &event {
            Event::Frame(frame) => frame.at(),
            Event::Disconnected { t } => at_seconds(*t),
        };
        if until.is_some_and(|until| at >= until) {
            break;
        }
        while let Some(now) = also_at.next_if(|&now| now <= at) {
            ask(&link, now);
        }
        ask(&link, at);
        match &event {
            Event::Frame(frame) => {
                if link.session.is_none() {
                    link.connect(at);
                }
                // A damaged frame changes nothing, as on a client.
                let _ = link.receive(frame, at);
            }
            Event::Disconnected { .. } => link.disconnect(at),
        }
        ask(&link, at);
    }
    for now in also_at {
        ask(&link, now);
    }
    link
}

/// What the driver makes of `frame` on a fresh session.
fn decoded(frame: &Frame) -> ThermomixSensorSession {
    let mut session = ThermomixSensor.open_session();
    let uuid = characteristic::named(&frame.characteristic).unwrap();
    let _ = session.on_frame(uuid, &frame.value, frame.at());
    session
}

/// The desk session's first frame that brings readings measured by the probe.
fn readings() -> Frame {
    frames(PROBE, DESK, "EstimatorCookStatus")
        .into_iter()
        .find(|frame| decoded(frame).snapshot().channels.iter().any(|c| c.measured_by_probe))
        .unwrap()
}

/// [`readings`] with one byte changed, which its checksum refuses.
fn damaged() -> Frame {
    let mut frame = readings();
    frame.value[2] ^= 0xff;
    frame
}

/// The charger's battery report, which carries no reading measured by the probe.
fn charger_battery() -> Frame {
    frames(PROBE, DESK, "M+Battery").into_iter().next().unwrap()
}

/// A charger's battery report that says the probe is in its charger.
fn docked_report() -> Frame {
    frames(PROBE, DESK, "M+Battery")
        .into_iter()
        .find(|frame| decoded(frame).snapshot().docked == Some(true))
        .unwrap()
}

/// A link that heard the probe, then saw it docked, then lost the connection, all before T.
fn docked_link() -> Link {
    let mut link = Link::new();
    link.connect(Timestamp::from_millis(1_000));
    link.receive(&readings(), Timestamp::from_millis(2_000)).unwrap();
    link.receive(&docked_report(), Timestamp::from_millis(3_000)).unwrap();
    link.disconnect(Timestamp::from_millis(4_000));
    assert_eq!(link.state(Timestamp::from_millis(4_000)), LinkState::Docked);
    link
}

/// A link that heard the probe, then lost the connection without the probe docked, before T.
fn lost_link() -> Link {
    let mut link = Link::new();
    link.connect(Timestamp::from_millis(1_000));
    link.receive(&readings(), Timestamp::from_millis(2_000)).unwrap();
    link.disconnect(Timestamp::from_millis(4_000));
    assert_eq!(link.state(Timestamp::from_millis(4_000)), LinkState::Lost);
    link
}

#[test]
fn damaged_frames_only() {
    let mut link = Link::new();
    link.connect(Timestamp::from_millis(1_000));
    link.receive(&readings(), T).unwrap();
    for second in 1..=threshold() / 1_000 {
        let at = T.plus_millis(second * 1_000);
        assert_eq!(link.receive(&damaged(), at), Err(FrameError::BadChecksum));
    }
    assert_eq!(link.last_heard(), Some(T));
    assert_eq!(link.state(T.plus_millis(threshold() - 1)), LinkState::Connected);
    assert_eq!(link.state(T.plus_millis(threshold())), LinkState::Silent { since: T });
}

#[test]
fn frame_from_the_charger_alone() {
    let mut link = Link::new();
    link.connect(Timestamp::from_millis(1_000));
    link.receive(&readings(), T).unwrap();
    link.receive(&charger_battery(), T.plus_millis(1_000)).unwrap();
    assert_eq!(link.last_heard(), Some(T));
}

#[test]
fn before_the_first_readings() {
    let mut link = Link::new();
    link.connect(T);
    for now in [T, T.plus_millis(threshold() - 1)] {
        assert_eq!(link.state(now), LinkState::Waiting);
    }
    assert_eq!(link.last_heard(), None);
}

#[test]
fn first_readings() {
    let mut link = Link::new();
    link.connect(Timestamp::from_millis(95_000));
    assert_eq!(link.state(T), LinkState::Waiting);
    link.receive(&readings(), T).unwrap();
    assert_eq!(link.state(T), LinkState::Connected);
    assert_eq!(link.last_heard(), Some(T));
}

#[test]
fn connection_goes_quiet() {
    let mut link = Link::new();
    link.connect(Timestamp::from_millis(1_000));
    link.receive(&readings(), T).unwrap();
    assert_eq!(link.state(T.plus_millis(threshold() - 1)), LinkState::Connected);
    assert_eq!(link.state(T.plus_millis(threshold())), LinkState::Silent { since: T });
}

#[test]
fn connection_that_never_brings_readings() {
    let mut link = Link::new();
    link.connect(T);
    assert_eq!(link.state(T.plus_millis(threshold())), LinkState::Silent { since: T });
    assert_eq!(link.last_heard(), None);
}

#[test]
fn reconnection_while_docked() {
    let mut link = docked_link();
    link.connect(T);
    link.receive(&docked_report(), T).unwrap();
    for now in [T.plus_millis(threshold()), T.plus_millis(10 * threshold())] {
        assert_eq!(link.state(now), LinkState::Docked);
    }
}

#[test]
fn probe_taken_out_again() {
    let mut link = docked_link();
    link.connect(Timestamp::from_millis(95_000));
    link.receive(&readings(), T).unwrap();
    assert_eq!(link.state(T), LinkState::Connected);
    assert_eq!(link.last_heard(), Some(T));
}

#[test]
fn reconnection_that_brings_nothing_after_docking() {
    let mut link = docked_link();
    link.connect(T);
    for now in [T, T.plus_millis(threshold() - 1)] {
        assert_eq!(link.state(now), LinkState::Docked);
    }
    assert_eq!(link.state(T.plus_millis(threshold())), LinkState::Silent { since: T });
}

#[test]
fn connection_that_ends_before_any_reading() {
    let mut link = Link::new();
    link.connect(T);
    link.disconnect(T.plus_millis(1_000));
    assert_eq!(link.state(T.plus_millis(1_000)), LinkState::Lost);
    assert_eq!(link.last_heard(), None);
}

#[test]
fn reconnection_that_brings_nothing() {
    let mut link = lost_link();
    link.connect(T);
    for now in [T, T.plus_millis(threshold() - 1)] {
        assert_eq!(link.state(now), LinkState::Lost);
    }
    assert_eq!(link.state(T.plus_millis(threshold())), LinkState::Silent { since: T });
}

#[test]
fn readings_resume() {
    let mut link = lost_link();
    link.connect(Timestamp::from_millis(95_000));
    link.receive(&readings(), T).unwrap();
    assert_eq!(link.state(T), LinkState::Connected);
    assert_eq!(link.last_heard(), Some(T));
}

// Requirement "Login refused". The Thermomix Sensor writes no login: its tracker is fed the
// snapshot a driver returns after a refused login, and the disconnection it then reports.

/// The snapshot of a session whose device refused the login, before any reading.
fn refused() -> Snapshot {
    Snapshot { login_refused: true, ..Snapshot::default() }
}

/// A link whose only connection, opened at 1 s, saw the login refused, then ended at 2 s.
fn refused_link() -> Link {
    let mut link = Link::new();
    link.tracker.on_connected(Timestamp::from_millis(1_000));
    link.tracker.update(&refused());
    link.tracker.on_disconnected(Disconnection::LoginRefused);
    link
}

#[test]
fn login_refused_on_an_open_connection() {
    let mut link = Link::new();
    link.tracker.on_connected(T);
    link.tracker.update(&refused());
    for now in [T, T.plus_millis(threshold())] {
        assert_eq!(link.state(now), LinkState::LoginRefused, "at {now:?}");
    }
}

#[test]
fn connection_that_ends_after_a_refused_login() {
    let link = refused_link();
    for now in [T, T.plus_millis(10 * threshold())] {
        assert_eq!(link.state(now), LinkState::LoginRefused, "at {now:?}");
    }
    assert_eq!(link.last_heard(), None);
}

#[test]
fn readings_after_a_refused_login() {
    let mut link = refused_link();
    link.connect(Timestamp::from_millis(95_000));
    link.receive(&readings(), T).unwrap();
    assert_eq!(link.state(T), LinkState::Connected);
    assert_eq!(link.last_heard(), Some(T));
}

#[test]
fn probe_docked_after_a_loss() {
    let mut link = lost_link();
    link.connect(T);
    link.receive(&docked_report(), T).unwrap();
    for now in [T, T.plus_millis(threshold())] {
        assert_eq!(link.state(now), LinkState::Docked);
    }
}

#[test]
fn reconnections_without_readings() {
    let mut link = Link::new();
    link.connect(Timestamp::from_millis(1_000));
    link.receive(&readings(), T).unwrap();
    link.disconnect(T.plus_millis(1_000));
    assert_eq!(link.last_heard(), Some(T));
    for opened in [20_000, 40_000] {
        link.connect(T.plus_millis(opened));
        assert_eq!(link.last_heard(), Some(T));
        link.disconnect(T.plus_millis(opened + 1_000));
        assert_eq!(link.last_heard(), Some(T));
    }
}

#[test]
fn every_recorded_session_ends_docked() {
    let recordings = sensor_recordings(recordings_within_reach());
    assert!(!recordings.is_empty(), "no recorded frame file within reach");
    for (probe, file) in recordings {
        let (mut heard, mut docked) = (false, false);
        let link = replay(&probe, &file, None, &[], |link, now| {
            if let Some(snapshot) = link.snapshot() {
                heard |= snapshot.channels.iter().any(|c| c.measured_by_probe);
                docked |= snapshot.docked == Some(true);
            }
            let expected = if docked {
                LinkState::Docked
            } else if heard {
                LinkState::Connected
            } else {
                LinkState::Waiting
            };
            assert_eq!(link.state(now), expected, "{file} at {now:?}");
        });
        assert!(docked, "{file}: the probe is reported docked");
        assert!(link.session.is_none(), "{file}: ends with the disconnection");
    }
}

/// The last new readings before the probe left its charger's reach, and the first after its
/// return, in seconds of the out-of-reach recording (`docs/research/2026-12-18-out-of-reach.md`).
const LEFT_REACH_AT: f64 = 45.844;
const BACK_IN_REACH_AT: f64 = 349.298;

#[test]
fn probe_taken_out_of_reach_on_an_open_connection() {
    let left = at_seconds(LEFT_REACH_AT);
    let back = at_seconds(BACK_IN_REACH_AT);
    let silent_from = left.plus_millis(threshold());
    let edges = [left.plus_millis(threshold() - 1), silent_from];
    let (mut heard, mut returned, mut docked) = (false, false, false);
    let link = replay(OUT_OF_REACH.0, OUT_OF_REACH.1, None, &edges, |link, now| {
        if let Some(snapshot) = link.snapshot() {
            for channel in snapshot.channels.iter().filter(|c| c.measured_by_probe) {
                heard = true;
                returned |= channel.received_at >= back;
            }
            docked |= snapshot.docked == Some(true);
        }
        let expected = if docked {
            LinkState::Docked
        } else if !heard {
            LinkState::Waiting
        } else if !returned && now >= silent_from {
            LinkState::Silent { since: left }
        } else {
            LinkState::Connected
        };
        assert_eq!(link.state(now), expected, "at {now:?}");
    });
    assert!(returned, "the probe comes back within reach");
    assert!(docked, "the probe is reported docked");
    assert!(link.session.is_none(), "ends with the disconnection");
}

#[test]
fn disconnection_mid_cook() {
    let cut = at_seconds(1000.0);
    let mut last_readings = None;
    let mut link = replay(PROBE, COOK, Some(cut), &[], |link, now| {
        let readings = link.snapshot().is_some_and(|snapshot| {
            snapshot.channels.iter().any(|c| c.measured_by_probe && c.received_at == now)
        });
        if readings {
            last_readings = Some(now);
        }
    });
    link.disconnect(cut);
    for now in [cut, cut.plus_millis(10 * threshold())] {
        assert_eq!(link.state(now), LinkState::Lost);
    }
    assert!(last_readings.is_some());
    assert_eq!(link.last_heard(), last_readings);
}

/// Fails only if the tracker gains hidden state: a clock, a random source, a `static`. Today
/// `no_std` and the `state(now)` signature leave it none, so this cannot fail yet. Kept on purpose
/// (reviewed 2026-12-18): it backs the spec's scenario, costs a few milliseconds, and catches such
/// state if it is ever added.
#[test]
fn same_answers_on_replay() {
    let recordings = sensor_recordings(recording_fixtures());
    assert!(!recordings.is_empty(), "no recorded frame file");
    for (probe, file) in recordings {
        let answers = || {
            let mut answers = Vec::new();
            replay(&probe, &file, None, &[], |link, now| {
                answers.push((now, link.state(now), link.last_heard()));
            });
            answers
        };
        assert_eq!(answers(), answers(), "{file}");
    }
}

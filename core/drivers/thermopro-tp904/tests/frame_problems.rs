//! Frame problems from the ThermoPro TP904 driver, fed recorded frames cut short or damaged: one
//! test per scenario of the `frame-problems` and `probe-drivers` specs that a driver answers.

#![expect(
    clippy::indexing_slicing,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_domain::driver::{Driver, FrameContent, GattOperation, Session, Uuid};
use rotisseur_domain::frame_problems::FrameHealth;
use rotisseur_testkit::{Frame, frames};
use rotisseur_thermopro_tp904::{ThermoproTp904, ThermoproTp904Session, characteristic};

const PROBE: &str = "thermopro-tp904";
const LOGIN_TRIAL: &str = "2026-12-23-login-trial.jsonl";
const REPLY: &str = "fff2";

/// The standard Battery Level characteristic, which this driver does not decode.
const BATTERY_LEVEL: Uuid = Uuid::from_u128(0x0000_2a19_0000_1000_8000_0080_5f9b_34fb);

/// A session and the frame health a client keeps beside it, across connections.
struct Monitor {
    session: ThermoproTp904Session,
    health: FrameHealth,
}

impl Monitor {
    fn new() -> Self {
        Self { session: ThermoproTp904.open_session(), health: FrameHealth::new() }
    }

    fn feed(&mut self, characteristic: Uuid, frame: &Frame) {
        let result = self.session.on_frame(characteristic, &frame.value, frame.at());
        self.health.record(ThermoproTp904.frame_content(characteristic), &result);
    }

    fn reconnect(&mut self) {
        self.session = ThermoproTp904.open_session();
    }

    fn problem(&self) -> Option<String> {
        self.health.problem().map(|problem| problem.to_string())
    }
}

/// The recording's temperature frames, command `30`.
fn temperature_frames() -> Vec<Frame> {
    frames(PROBE, LOGIN_TRIAL, REPLY).into_iter().filter(|frame| frame.value[0] == 0x30).collect()
}

/// The frame cut before its checksum: its first 10 bytes.
fn cut(frame: &Frame) -> Frame {
    Frame { value: frame.value[..10].to_vec(), ..frame.clone() }
}

/// The frame whole, with one byte of probe 1's slot altered and the checksum left as it was.
fn damaged(frame: &Frame) -> Frame {
    let mut value = frame.value.clone();
    value[5] ^= 0x01;
    Frame { value, ..frame.clone() }
}

#[test]
fn every_characteristic_the_connection_script_reads_or_subscribes_to_has_a_content() {
    let mut read = 0;
    for operation in ThermoproTp904.connection_script() {
        match operation {
            GattOperation::Read(id) | GattOperation::Subscribe(id) => {
                read += 1;
                assert!(ThermoproTp904.frame_content(id.characteristic).is_some(), "{operation:?}");
            }
            GattOperation::Write(..) => {}
        }
    }
    assert_eq!(read, 1);
}

#[test]
fn the_written_characteristic_and_one_outside_the_script_have_none() {
    assert_eq!(ThermoproTp904.frame_content(characteristic::COMMAND), None);
    assert_eq!(ThermoproTp904.frame_content(BATTERY_LEVEL), None);
    assert_eq!(
        ThermoproTp904.frame_content(characteristic::REPLY),
        Some(FrameContent::Temperatures)
    );
}

#[test]
fn cut_frames() {
    let mut monitor = Monitor::new();
    for temperature in &temperature_frames()[..3] {
        monitor.feed(characteristic::REPLY, &cut(temperature));
    }
    assert_eq!(monitor.problem().as_deref(), Some("F1 · temperatures · 3"));
}

#[test]
fn damaged_frames() {
    let mut monitor = Monitor::new();
    for temperature in &temperature_frames()[..4] {
        monitor.feed(characteristic::REPLY, &damaged(temperature));
    }
    assert_eq!(monitor.problem().as_deref(), Some("F2 · temperatures · 4"));
}

#[test]
fn two_rejections() {
    let mut monitor = Monitor::new();
    for temperature in &temperature_frames()[..2] {
        monitor.feed(characteristic::REPLY, &cut(temperature));
    }
    assert_eq!(monitor.problem(), None);
}

#[test]
fn whole_temperature_frame() {
    let temperatures = temperature_frames();
    let mut monitor = Monitor::new();
    for temperature in &temperatures[..3] {
        monitor.feed(characteristic::REPLY, &cut(temperature));
    }
    monitor.feed(characteristic::REPLY, &temperatures[3]);
    assert_eq!(monitor.problem(), None);
    for temperature in &temperatures[4..7] {
        monitor.feed(characteristic::REPLY, &cut(temperature));
    }
    assert_eq!(monitor.problem().as_deref(), Some("F1 · temperatures · 3"));
}

#[test]
fn reconnection() {
    let temperatures = temperature_frames();
    let mut monitor = Monitor::new();
    for temperature in &temperatures[..5] {
        monitor.feed(characteristic::REPLY, &cut(temperature));
    }
    monitor.reconnect();
    assert_eq!(monitor.problem().as_deref(), Some("F1 · temperatures · 5"));
    monitor.feed(characteristic::REPLY, &cut(&temperatures[5]));
    assert_eq!(monitor.problem().as_deref(), Some("F1 · temperatures · 6"));
}

#[test]
fn unknown_characteristic() {
    let temperatures = temperature_frames();
    let mut monitor = Monitor::new();
    for temperature in &temperatures[..3] {
        monitor.feed(characteristic::REPLY, &cut(temperature));
    }
    monitor.feed(BATTERY_LEVEL, &temperatures[3]);
    monitor.feed(BATTERY_LEVEL, &cut(&temperatures[4]));
    assert_eq!(monitor.problem().as_deref(), Some("F1 · temperatures · 3"));
}

#[test]
fn latest_rejection_names_the_code() {
    let temperatures = temperature_frames();
    let mut monitor = Monitor::new();
    for temperature in &temperatures[..2] {
        monitor.feed(characteristic::REPLY, &cut(temperature));
    }
    monitor.feed(characteristic::REPLY, &damaged(&temperatures[2]));
    assert_eq!(monitor.problem().as_deref(), Some("F2 · temperatures · 3"));
}

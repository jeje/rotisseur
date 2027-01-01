//! Frame problems from the Thermomix Sensor driver, fed recorded frames cut short or damaged: one
//! test per scenario of the `frame-problems` and `probe-drivers` specs that a driver answers.

#![expect(
    clippy::indexing_slicing,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_domain::driver::{Driver, FrameContent, GattOperation, Session, Uuid};
use rotisseur_domain::frame_problems::FrameHealth;
use rotisseur_testkit::{Frame, frames};
use rotisseur_thermomix_sensor::{ThermomixSensor, ThermomixSensorSession, characteristic};

const PROBE: &str = "thermomix-sensor";
const COOK: &str = "2026-12-16-tm7-cook.jsonl";

/// The standard Battery Level characteristic, which this driver does not decode.
const BATTERY_LEVEL: Uuid = Uuid::from_u128(0x0000_2a19_0000_1000_8000_0080_5f9b_34fb);

/// A session and the frame health a client keeps beside it, across connections.
struct Monitor {
    session: ThermomixSensorSession,
    health: FrameHealth,
}

impl Monitor {
    fn new() -> Self {
        Self { session: ThermomixSensor.open_session(), health: FrameHealth::new() }
    }

    fn feed(&mut self, characteristic: Uuid, frame: &Frame) {
        let result = self.session.on_frame(characteristic, &frame.value, frame.at());
        self.health.record(ThermomixSensor.frame_content(characteristic), &result);
    }

    fn reconnect(&mut self) {
        self.session = ThermomixSensor.open_session();
    }

    fn problem(&self) -> Option<String> {
        self.health.problem().map(|problem| problem.to_string())
    }
}

fn status_frames() -> Vec<Frame> {
    frames(PROBE, COOK, "EstimatorCookStatus")
}

fn temperature_frames() -> Vec<Frame> {
    frames(PROBE, COOK, "ProbeTemp")
}

/// The frame as a phone that keeps the default MTU receives it: its first 20 bytes.
fn cut(frame: &Frame) -> Frame {
    Frame { value: frame.value[..20].to_vec(), ..frame.clone() }
}

/// The frame whole, with one byte of its readings altered.
fn damaged(frame: &Frame) -> Frame {
    let mut value = frame.value.clone();
    value[2] ^= 0x01;
    Frame { value, ..frame.clone() }
}

#[test]
fn every_characteristic_of_the_connection_script_has_a_content() {
    for operation in ThermomixSensor.connection_script() {
        let (GattOperation::Read(id) | GattOperation::Subscribe(id)) = operation else {
            continue;
        };
        assert!(ThermomixSensor.frame_content(id.characteristic).is_some(), "{operation:?}");
    }
}

#[test]
fn a_characteristic_outside_the_connection_script_has_none() {
    assert_eq!(ThermomixSensor.frame_content(BATTERY_LEVEL), None);
    assert_eq!(
        ThermomixSensor.frame_content(characteristic::ESTIMATOR_COOK_STATUS),
        Some(FrameContent::CookStatus)
    );
}

#[test]
fn cut_status_frames_among_whole_temperature_frames() {
    let (statuses, temperatures) = (status_frames(), temperature_frames());
    let mut monitor = Monitor::new();
    for (i, (status, temperature)) in statuses.iter().zip(&temperatures).take(3).enumerate() {
        assert_eq!(monitor.problem(), None, "before cut frame {}", i + 1);
        monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &cut(status));
        monitor.feed(characteristic::PROBE_TEMP, temperature);
    }
    assert_eq!(monitor.problem().as_deref(), Some("F1 · status · 3"));
}

#[test]
fn two_rejections() {
    let mut monitor = Monitor::new();
    for status in &status_frames()[..2] {
        monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &cut(status));
    }
    assert_eq!(monitor.problem(), None);
}

#[test]
fn whole_status_frame() {
    let statuses = status_frames();
    let mut monitor = Monitor::new();
    for status in &statuses[..3] {
        monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &cut(status));
    }
    monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &statuses[3]);
    assert_eq!(monitor.problem(), None);
    for status in &statuses[4..7] {
        monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &cut(status));
    }
    assert_eq!(monitor.problem().as_deref(), Some("F1 · status · 3"));
}

#[test]
fn reconnection() {
    let statuses = status_frames();
    let mut monitor = Monitor::new();
    for status in &statuses[..5] {
        monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &cut(status));
    }
    monitor.reconnect();
    assert_eq!(monitor.problem().as_deref(), Some("F1 · status · 5"));
    monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &cut(&statuses[5]));
    assert_eq!(monitor.problem().as_deref(), Some("F1 · status · 6"));
}

#[test]
fn unknown_characteristic() {
    let statuses = status_frames();
    let mut monitor = Monitor::new();
    for status in &statuses[..3] {
        monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &cut(status));
    }
    monitor.feed(BATTERY_LEVEL, &statuses[3]);
    monitor.feed(BATTERY_LEVEL, &cut(&statuses[4]));
    assert_eq!(monitor.problem().as_deref(), Some("F1 · status · 3"));
}

#[test]
fn cut_frames() {
    let mut monitor = Monitor::new();
    for status in &status_frames()[..3] {
        monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &cut(status));
    }
    assert_eq!(monitor.problem().as_deref(), Some("F1 · status · 3"));
}

#[test]
fn damaged_frames() {
    let mut monitor = Monitor::new();
    for status in &status_frames()[..4] {
        monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &damaged(status));
    }
    assert_eq!(monitor.problem().as_deref(), Some("F2 · status · 4"));
}

#[test]
fn latest_rejection_names_the_code() {
    let statuses = status_frames();
    let mut monitor = Monitor::new();
    for status in &statuses[..2] {
        monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &cut(status));
    }
    monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &damaged(&statuses[2]));
    assert_eq!(monitor.problem().as_deref(), Some("F2 · status · 3"));
}

#[test]
fn two_contents_rejected() {
    let (statuses, temperatures) = (status_frames(), temperature_frames());
    let mut monitor = Monitor::new();
    for status in &statuses[..4] {
        monitor.feed(characteristic::ESTIMATOR_COOK_STATUS, &cut(status));
    }
    for temperature in &temperatures[..3] {
        monitor.feed(
            characteristic::PROBE_TEMP,
            &Frame { value: temperature.value[..8].to_vec(), ..temperature.clone() },
        );
    }
    assert_eq!(monitor.problem().as_deref(), Some("F1 · status · 4"));
}

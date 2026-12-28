//! The `frame-log` scenarios of the core, on the test clock: the lines a client writes when its
//! frame log is enabled. Whether the log is enabled is the client's, tested with the client.

#![expect(
    clippy::indexing_slicing,
    clippy::panic,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_core::DRIVERS;
use rotisseur_core::driver::{Driver, Uuid};
use rotisseur_core::frame_log::FrameLog;
use rotisseur_core::model::Timestamp;
use rotisseur_testkit::{Event, at_seconds, hex, recording, recording_fixtures};
use serde_json::{Map, Value};

/// A made-up characteristic, the one the scenarios name `Example`.
const EXAMPLE: Uuid = Uuid::from_u128(0x0000_0001_0000_1000_8000_0000_0000_0001);

const NAMES: [(&str, Uuid); 1] = [("Example", EXAMPLE)];

fn at(millis: u64) -> Timestamp {
    Timestamp::from_millis(millis)
}

// One line per frame

#[test]
fn frame_of_a_named_characteristic() {
    let mut log = FrameLog::new(&NAMES);
    let _ = log.connected(at(10_000));
    let value = [0x0a, 0x1b, 0x2c, 0x3d];
    assert_eq!(
        log.frame(EXAMPLE, &value, at(557_215)).to_string(),
        r#"{"t":547.215,"char":"Example","len":4,"hex":"0a1b2c3d"}"#
    );
}

#[test]
fn characteristic_the_driver_does_not_name() {
    let unnamed = Uuid::from_u128(0x0123_4567_89ab_cdef_0123_4567_89ab_cdef);
    let mut log = FrameLog::new(&NAMES);
    let _ = log.connected(at(0));
    assert_eq!(
        log.frame(unnamed, &[0xff], at(1)).to_string(),
        r#"{"t":0.001,"char":"01234567-89ab-cdef-0123-456789abcdef","len":1,"hex":"ff"}"#
    );
}

#[test]
fn unknown_driver_key() {
    let mut log = FrameLog::for_driver("retired-probe");
    let _ = log.connected(at(0));
    assert_eq!(
        log.frame(EXAMPLE, &[], at(0)).to_string(),
        r#"{"t":0.000,"char":"00000001-0000-1000-8000-000000000001","len":0,"hex":""}"#
    );
}

// Time since the first connection

#[test]
fn reconnection() {
    let mut log = FrameLog::new(&NAMES);
    let _ = log.connected(at(1_000));
    let _ = log.disconnected(at(30_000));
    let _ = log.connected(at(31_000));
    assert_eq!(
        log.frame(EXAMPLE, &[0x00], at(61_500)).to_string(),
        r#"{"t":60.500,"char":"Example","len":1,"hex":"00"}"#
    );
}

// Link events

#[test]
fn connection_mtu_and_disconnection() {
    let mut log = FrameLog::new(&NAMES);
    let lines = [
        log.connected(at(0)).to_string(),
        log.mtu(247, at(120)).to_string(),
        log.disconnected(at(2_000)).to_string(),
    ];
    assert_eq!(
        lines,
        [
            r#"{"t":0.000,"event":"connected"}"#,
            r#"{"t":0.120,"event":"mtu","mtu":247}"#,
            r#"{"t":2.000,"event":"disconnected"}"#,
        ]
    );
}

// Every recorded frame

/// `line` as a JSON object, whose fields are exactly `fields`.
fn object(line: &str, fields: &[&str]) -> Map<String, Value> {
    let Value::Object(object) = serde_json::from_str(line).unwrap() else {
        panic!("not a JSON object: {line}");
    };
    let mut keys: Vec<&str> = object.keys().map(String::as_str).collect();
    keys.sort_unstable();
    let mut expected = fields.to_vec();
    expected.sort_unstable();
    assert_eq!(keys, expected, "{line}");
    object
}

/// The characteristic that the driver of `probe` names `name`.
fn named(probe: &str, name: &str) -> Uuid {
    DRIVERS
        .iter()
        .filter(|driver| driver.key() == probe)
        .flat_map(Driver::characteristic_names)
        .find(|(n, _)| *n == name)
        .map_or_else(|| panic!("{probe}: no characteristic {name}"), |(_, uuid)| *uuid)
}

/// The time of a line, on the test clock.
fn time(object: &Map<String, Value>) -> Timestamp {
    at_seconds(object["t"].as_f64().unwrap())
}

#[test]
fn every_recorded_frame() {
    let mut frames = 0;
    for (probe, file) in recording_fixtures() {
        let mut log = FrameLog::for_driver(&probe);
        let _ = log.connected(at(0));
        for event in recording(&probe, &file) {
            match event {
                Event::Frame(frame) => {
                    let uuid = named(&probe, &frame.characteristic);
                    let line = log.frame(uuid, &frame.value, frame.at()).to_string();
                    let object = object(&line, &["t", "char", "len", "hex"]);
                    assert_eq!(time(&object), frame.at(), "{probe}/{file}: {line}");
                    assert_eq!(object["char"], frame.characteristic.as_str(), "{line}");
                    assert_eq!(object["len"], frame.value.len(), "{line}");
                    assert_eq!(hex(object["hex"].as_str().unwrap()), frame.value, "{line}");
                    frames += 1;
                }
                Event::Disconnected { t } => {
                    let line = log.disconnected(at_seconds(t)).to_string();
                    let object = object(&line, &["t", "event"]);
                    assert_eq!(time(&object), at_seconds(t), "{probe}/{file}: {line}");
                    assert_eq!(object["event"], "disconnected", "{line}");
                }
            }
        }
    }
    assert!(frames > 0, "no recorded frame");
}

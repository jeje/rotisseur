//! The `core-bindings` scenarios of the frame log: the bindings write the core's lines.

#![expect(clippy::panic, reason = "test code: a failure stops the test, which is how a test fails")]

use rotisseur_core::driver::{Driver, Uuid};
use rotisseur_core::model::Timestamp;
use rotisseur_core::{DRIVERS, frame_log};
use rotisseur_testkit::{Event, at_seconds, recording, recording_fixtures};
use rotisseur_uniffi::FrameLog;

/// A characteristic that no driver names.
const UNNAMED: Uuid = Uuid::from_u128(0x0123_4567_89ab_cdef_0123_4567_89ab_cdef);

/// The characteristic that the driver of `probe` names `name`.
fn named(probe: &str, name: &str) -> Uuid {
    DRIVERS
        .iter()
        .filter(|driver| driver.key() == probe)
        .flat_map(Driver::characteristic_names)
        .find(|(n, _)| *n == name)
        .map_or_else(|| panic!("{probe}: no characteristic {name}"), |(_, uuid)| *uuid)
}

#[test]
fn recorded_frames_through_the_bindings() {
    let mut lines = 0;
    for (probe, file) in recording_fixtures() {
        let mut core = frame_log::FrameLog::for_driver(&probe);
        let bound = FrameLog::new(probe.clone());
        let start = Timestamp::from_millis(0);
        assert_eq!(bound.connected(0), core.connected(start).to_string(), "{probe}/{file}");
        assert_eq!(bound.mtu(247, 0), core.mtu(247, start).to_string(), "{probe}/{file}");
        for event in recording(&probe, &file) {
            let (bound_line, core_line) = match event {
                Event::Frame(frame) => {
                    let uuid = named(&probe, &frame.characteristic);
                    let at = frame.at();
                    (
                        bound.frame(uuid, frame.value.clone(), at.millis()),
                        core.frame(uuid, &frame.value, at).to_string(),
                    )
                }
                Event::Disconnected { t } => {
                    let at = at_seconds(t);
                    (bound.disconnected(at.millis()), core.disconnected(at).to_string())
                }
            };
            assert_eq!(bound_line, core_line, "{probe}/{file}");
            lines += 1;
        }
    }
    assert!(lines > 0, "no recorded line");
}

#[test]
fn unknown_driver_key() {
    let bound = FrameLog::new("retired-probe".to_owned());
    let _ = bound.connected(1_000);
    assert_eq!(
        bound.frame(UNNAMED, vec![0xab], 1_250),
        r#"{"t":0.250,"char":"01234567-89ab-cdef-0123-456789abcdef","len":1,"hex":"ab"}"#
    );
}

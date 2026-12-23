//! The Thermomix Sensor driver against the recorded fixtures: one test per scenario of the
//! `thermomix-sensor-driver` and `probe-model` specs, and every key frame of `expected.json`.

#![expect(
    clippy::expect_used,
    clippy::indexing_slicing,
    clippy::panic,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]
#![expect(
    clippy::float_cmp,
    reason = "temperatures are multiples of 1/32 °C and recording times have three decimals: both \
              compare exactly"
)]

use std::collections::BTreeMap;

use rotisseur_domain::driver::{Disconnection, Driver, FrameError, GattOperation, Session};
use rotisseur_domain::model::{Capability, ChannelKind, CookState, CookStatus, Snapshot};
use rotisseur_testkit::{
    Event, Frame, OUT_OF_REACH, Scan, at_seconds, expected_frames, frames, hex, recording,
    recording_fixtures, with_advertisement,
};
use rotisseur_thermomix_sensor::{
    ThermomixSensor, ThermomixSensorSession, characteristic, crc16_xmodem,
};
use serde::Deserialize;

const PROBE: &str = "thermomix-sensor";
const CHARGER: &str = "advertisement-charger.json";
const DESK: &str = "2026-12-16-desk.jsonl";
const COOK: &str = "2026-12-16-tm7-cook.jsonl";
const STATUS: &str = "EstimatorCookStatus";

fn feed(session: &mut ThermomixSensorSession, frame: &Frame) -> Result<(), FrameError> {
    let uuid = characteristic::named(&frame.characteristic)
        .unwrap_or_else(|| panic!("unknown characteristic {}", frame.characteristic));
    session.on_frame(uuid, &frame.value, frame.at())
}

/// A fresh session after one frame.
fn decode(frame: &Frame) -> Snapshot {
    let mut session = ThermomixSensor.open_session();
    feed(&mut session, frame).unwrap();
    *session.snapshot()
}

fn status_frame(t: f64) -> Frame {
    Frame { t, characteristic: STATUS.into(), value: Vec::new() }
}

fn rest_frame() -> Frame {
    Frame {
        value: hex("00009402e002000000000000000000000000ffffffff000000005050d75886"),
        ..status_frame(1064.247)
    }
}

fn first_status_in_state(file: &str, state: u8) -> Frame {
    frames(PROBE, file, STATUS).into_iter().find(|f| f.value[1] == state).unwrap()
}

fn core(snapshot: &Snapshot) -> f32 {
    snapshot.channels.get(ChannelKind::Core).unwrap().celsius
}

fn ambient(snapshot: &Snapshot) -> f32 {
    snapshot.channels.get(ChannelKind::Ambient).unwrap().celsius
}

fn cook(snapshot: &Snapshot) -> CookStatus {
    snapshot.cook.unwrap()
}

/// Independent reading of the temperatures of a status frame (`docs/PROTOCOL.md` § 4.2).
fn status_temperatures(value: &[u8]) -> (f32, f32) {
    let word = |o: usize| f32::from(i16::from_le_bytes([value[o], value[o + 1]])) / 32.0;
    (word(2), word(4))
}

// Charger discovery

#[test]
fn charger_advertising() {
    with_advertisement(PROBE, CHARGER, Scan::Active, |advertisement| {
        assert!(ThermomixSensor.discovery_filter().matches(advertisement));
    });
}

#[test]
fn charger_advertising_packet_alone() {
    with_advertisement(PROBE, CHARGER, Scan::Passive, |advertisement| {
        assert_eq!(advertisement.local_name, None, "the name travels in the scan response");
        assert!(ThermomixSensor.discovery_filter().matches(advertisement));
    });
}

// Core and ambient temperatures

#[test]
fn frame_at_rest() {
    let snapshot = decode(&rest_frame());
    assert_eq!(core(&snapshot), 20.625);
    assert_eq!(ambient(&snapshot), 23.0);
}

#[test]
fn status_frames_first() {
    let mut session = ThermomixSensor.open_session();
    let mut latest_status = None;
    let mut probe_temp_differed = false;
    for event in recording(PROBE, COOK) {
        let Event::Frame(frame) = event else { continue };
        feed(&mut session, &frame).unwrap();
        if frame.characteristic == STATUS {
            latest_status = Some(status_temperatures(&frame.value));
        }
        let Some((status_core, status_ambient)) = latest_status else { continue };
        let snapshot = session.snapshot();
        if frame.characteristic == "ProbeTemp" {
            let probe_temp_core =
                f32::from(i16::from_le_bytes([frame.value[0], frame.value[1]])) / 32.0;
            probe_temp_differed |= probe_temp_core != status_core;
        }
        assert_eq!(
            (core(snapshot), ambient(snapshot)),
            (status_core, status_ambient),
            "t={}",
            frame.t
        );
    }
    assert!(probe_temp_differed, "the recording must hold ProbeTemp frames the status overrides");
}

#[test]
fn fallback_on_probe_temp() {
    let mut session = ThermomixSensor.open_session();
    let mut first = None;
    for event in recording(PROBE, COOK) {
        let Event::Frame(frame) = event else { continue };
        if frame.characteristic == STATUS {
            continue;
        }
        feed(&mut session, &frame).unwrap();
        if frame.characteristic == "ProbeTemp" {
            let word = |o: usize| {
                f32::from(i16::from_le_bytes([frame.value[o], frame.value[o + 1]])) / 32.0
            };
            let snapshot = session.snapshot();
            assert_eq!((core(snapshot), ambient(snapshot)), (word(0), word(10)), "t={}", frame.t);
            first.get_or_insert((word(0), word(10)));
        }
    }
    assert_eq!(first, Some((5.625, 19.0625)));
}

// Ambient never below the core

/// The core and the ambient after each frame of a recording of the probe, replayed in one
/// session per connection, from the first frame that gives both.
fn readings(file: &str) -> Vec<(f64, f32, f32)> {
    let mut session = ThermomixSensor.open_session();
    let mut readings = Vec::new();
    for event in recording(PROBE, file) {
        match event {
            Event::Frame(frame) => {
                feed(&mut session, &frame).unwrap();
                let channels = &session.snapshot().channels;
                if let (Some(core), Some(ambient)) =
                    (channels.get(ChannelKind::Core), channels.get(ChannelKind::Ambient))
                {
                    readings.push((frame.t, core.celsius, ambient.celsius));
                }
            }
            Event::Disconnected { .. } => session = ThermomixSensor.open_session(),
        }
    }
    readings
}

#[test]
fn recorded_fixtures() {
    let files: Vec<String> = recording_fixtures()
        .into_iter()
        .filter_map(|(probe, file)| (probe == PROBE).then_some(file))
        .collect();
    assert!(files.len() >= 3, "the recordings on a desk, of a cook and out of reach: {files:?}");
    for file in &files {
        let readings = readings(file);
        assert!(!readings.is_empty(), "{file} gives no reading");
        for (t, core, ambient) in readings {
            assert!(ambient >= core, "{file} t={t}: ambient {ambient} °C below core {core} °C");
        }
    }
}

#[test]
fn ambient_equal_to_the_core() {
    let readings = readings(OUT_OF_REACH.1);
    assert!(
        readings.iter().any(|&(_, core, ambient)| ambient == core),
        "the recording out of reach must hold readings with both equal"
    );
}

#[test]
fn status_frames_stop() {
    // Status frames removed after STOP, as if the charger stopped sending them.
    const STOP: f64 = 600.0;
    let mut session = ThermomixSensor.open_session();
    let mut last_status = None;
    let mut fell_back = false;
    for event in recording(PROBE, COOK) {
        let Event::Frame(frame) = event else { continue };
        if frame.characteristic == STATUS {
            if frame.t > STOP {
                continue;
            }
            last_status = Some((frame.t, status_temperatures(&frame.value)));
        }
        feed(&mut session, &frame).unwrap();
        let Some((status_t, from_status)) = last_status else { continue };
        if frame.characteristic == "ProbeTemp" {
            let word = |o: usize| {
                f32::from(i16::from_le_bytes([frame.value[o], frame.value[o + 1]])) / 32.0
            };
            let status_current = frame.t - status_t < 5.0;
            let expected = if status_current {
                from_status
            } else {
                fell_back = true;
                (word(0), word(10))
            };
            let snapshot = session.snapshot();
            assert_eq!((core(snapshot), ambient(snapshot)), expected, "t={}", frame.t);
            // Only status frames carry the signal: once they stop, it is no longer known.
            assert_eq!(snapshot.signal_dbm.is_some(), status_current, "t={}", frame.t);
        }
    }
    assert!(fell_back, "the recording must go on after the status frames stop");
}

// Cook state mapping

#[test]
fn target_reached() {
    let snapshot = decode(&first_status_in_state(COOK, 0x06));
    assert_eq!(cook(&snapshot).state, CookState::TargetReached);
    assert_eq!(core(&snapshot), 65.0);
    assert_eq!(cook(&snapshot).remaining_seconds, Some(0));
}

#[test]
fn every_recorded_state_is_mapped() {
    for frame in frames(PROBE, COOK, STATUS).iter().chain(&frames(PROBE, DESK, STATUS)) {
        let expected = match frame.value[1] {
            0x00 => CookState::Idle,
            0x01 => CookState::TargetSet,
            0x02 => CookState::Cooking,
            0x06 => CookState::TargetReached,
            other => panic!("state {other:#04x} was not recorded"),
        };
        assert_eq!(cook(&decode(frame)).state, expected);
    }
}

// Remaining time from the charger

#[test]
fn before_the_first_estimate() {
    let status = cook(&decode(&first_status_in_state(COOK, 0x02)));
    assert_eq!(status.remaining_seconds, None);
    assert_eq!(status.elapsed_cooking_seconds, Some(0));
}

#[test]
fn first_estimate() {
    let frame = frames(PROBE, COOK, STATUS).into_iter().find(|f| f.t == 547.215).unwrap();
    assert_eq!(cook(&decode(&frame)).remaining_seconds, Some(2671));
}

#[test]
fn idle_charger() {
    let frame = rest_frame();
    assert_eq!(&frame.value[10..14], &[0, 0, 0, 0], "the field holds zero");
    assert_eq!(cook(&decode(&frame)).remaining_seconds, None);
}

// Elapsed cooking time

#[test]
fn time_to_target() {
    let status = cook(&decode(&first_status_in_state(COOK, 0x06)));
    assert_eq!(status.elapsed_cooking_seconds, Some(1594));
}

#[test]
fn cook_reset_after_the_target() {
    let statuses = frames(PROBE, COOK, STATUS);
    let target = statuses.iter().position(|f| f.value[1] == 0x06).unwrap();
    let reset = statuses[target..].iter().find(|f| f.value[1] == 0x00).unwrap();
    assert_eq!(&reset.value[18..22], &[0x7f, 0xff, 0xff, 0xff], "the field reads 0xFFFFFF7F");
    assert_eq!(cook(&decode(reset)).elapsed_cooking_seconds, None);
}

// Cook target

#[test]
fn target_set_on_the_thermomix() {
    let setups = frames(PROBE, COOK, "EstimatorCookSetup");
    let during_the_cook: Vec<_> = setups.iter().filter(|frame| frame.value[0] != 0x00).collect();
    assert_eq!(during_the_cook.len(), 2);
    for frame in during_the_cook {
        assert_eq!(cook(&decode(frame)).target_celsius, Some(65.0), "t={}", frame.t);
    }
}

#[test]
fn cook_ended() {
    // The last setup of the recorded cook keeps 65 °C in bytes 1-2, in the idle state.
    let setups = frames(PROBE, COOK, "EstimatorCookSetup");
    let ended = setups.last().unwrap();
    assert_eq!(ended.value, hex("00200800000000"));
    let status = cook(&decode(ended));
    assert_eq!(status.state, CookState::Idle);
    assert_eq!(status.target_celsius, None);
}

#[test]
fn new_cook_after_an_ended_one() {
    // The start of the recorded cook, replayed after its end as the next cook on the same
    // connection: its status first, as the order of the two characteristics is not known.
    let mut session = ThermomixSensor.open_session();
    let mut end = 0.0;
    for event in recording(PROBE, COOK) {
        let Event::Frame(frame) = event else { continue };
        feed(&mut session, &frame).unwrap();
        end = frame.t;
    }
    let status = first_status_in_state(COOK, 0x01);
    feed(&mut session, &Frame { t: end + 1.0, ..status }).unwrap();
    assert_eq!(cook(session.snapshot()).state, CookState::TargetSet);
    assert_eq!(cook(session.snapshot()).target_celsius, None);
    // The fixtures hold no setup in the target set state: the first one is in the cooking state.
    let setup = frames(PROBE, COOK, "EstimatorCookSetup").remove(0);
    feed(&mut session, &Frame { t: end + 1.5, ..setup }).unwrap();
    assert_eq!(cook(session.snapshot()).target_celsius, Some(65.0));
}

#[test]
fn setup_read_at_rest_holds_no_target() {
    // The value `docs/PROTOCOL.md` § 3 gives at rest: seven zero bytes.
    let frame = Frame { t: 0.0, characteristic: "EstimatorCookSetup".into(), value: vec![0; 7] };
    let status = cook(&decode(&frame));
    assert_eq!(status.state, CookState::Idle);
    assert_eq!(status.target_celsius, None);
}

#[test]
fn setup_changed_before_the_first_status() {
    let mut session = ThermomixSensor.open_session();
    let setup = |t, value: &str| Frame {
        t,
        characteristic: "EstimatorCookSetup".into(),
        value: hex(value),
    };
    feed(&mut session, &setup(0.0, "00000000000000")).unwrap();
    feed(&mut session, &setup(1.0, "02200800000000")).unwrap();
    let status = cook(session.snapshot());
    assert_eq!(status.state, CookState::Cooking);
    assert_eq!(status.target_celsius, Some(65.0));
}

#[test]
fn target_carried_by_later_status_frames() {
    let mut session = ThermomixSensor.open_session();
    let mut ended = false;
    for event in recording(PROBE, COOK) {
        let Event::Frame(frame) = event else { continue };
        feed(&mut session, &frame).unwrap();
        if frame.t > 129.161 && frame.characteristic == STATUS {
            // Until the cook ends: the idle state has no target.
            let idle = frame.value[1] == 0x00;
            ended |= idle;
            let expected = (!idle).then_some(65.0);
            assert_eq!(cook(session.snapshot()).target_celsius, expected, "t={}", frame.t);
        }
    }
    assert!(ended, "the recording must go on after the cook ends");
}

// Checksum verified

#[test]
fn every_recorded_frame_passes() {
    for file in [DESK, COOK] {
        let statuses = frames(PROBE, file, STATUS);
        assert_ne!(statuses.len(), 0);
        for frame in &statuses {
            let mut session = ThermomixSensor.open_session();
            assert_eq!(feed(&mut session, frame), Ok(()), "{file} t={}", frame.t);
            let mut altered = frame.clone();
            altered.value[29] ^= 0x01;
            assert_eq!(feed(&mut session, &altered), Err(FrameError::BadChecksum));
            altered.value[30] ^= 0xff;
            assert_eq!(feed(&mut session, &altered), Err(FrameError::BadChecksum));
        }
    }
}

#[test]
fn wrong_lengths_are_rejected() {
    let mut session = ThermomixSensor.open_session();
    let mut short = rest_frame();
    short.value.pop();
    assert_eq!(
        feed(&mut session, &short),
        Err(FrameError::WrongLength { expected: 31, actual: 30 })
    );
    // What a client receives at the default MTU of 23: 20 bytes (docs/PROTOCOL.md § 3).
    short.value.truncate(20);
    assert_eq!(
        feed(&mut session, &short),
        Err(FrameError::WrongLength { expected: 31, actual: 20 })
    );
    assert_eq!(*session.snapshot(), Snapshot::default());
}

// Coexistence with the Thermomix

#[test]
fn connection_script_audit() {
    let script = ThermomixSensor.connection_script();
    assert_ne!(script.len(), 0);
    for operation in script {
        assert!(
            matches!(operation, GattOperation::Read(_) | GattOperation::Subscribe(_)),
            "{operation:?}"
        );
    }
}

#[test]
fn subscribed_before_read() {
    let script = ThermomixSensor.connection_script();
    let status = script
        .iter()
        .position(|op| matches!(op, GattOperation::Subscribe(c) if c.characteristic == characteristic::ESTIMATOR_COOK_STATUS))
        .unwrap();
    for (i, operation) in script.iter().enumerate() {
        if let GattOperation::Read(read) = operation {
            assert!(script[..i].contains(&GattOperation::Subscribe(*read)), "{operation:?}");
            assert!(i < status, "{operation:?} after the status subscription");
        }
    }
}

// Probe docked

#[test]
fn end_of_a_cook() {
    let mut session = ThermomixSensor.open_session();
    let mut docked_at = None;
    let mut disconnected = None;
    for event in recording(PROBE, COOK) {
        match event {
            Event::Frame(frame) => {
                feed(&mut session, &frame).unwrap();
                if docked_at.is_none() && session.snapshot().docked == Some(true) {
                    docked_at = Some(frame.t);
                }
            }
            Event::Disconnected { t } => {
                disconnected = Some((t, session.on_disconnected(at_seconds(t))));
            }
        }
    }
    let docked_at = docked_at.expect("docked before the disconnection");
    let (t, how) = disconnected.unwrap();
    assert!(docked_at < t && t - docked_at < 7.0, "docked at {docked_at}, disconnected at {t}");
    assert_eq!(how, Disconnection::ProbeDocked);
}

#[test]
fn undocked_disconnection_is_lost() {
    let mut session = ThermomixSensor.open_session();
    feed(&mut session, &rest_frame()).unwrap();
    assert_eq!(session.on_disconnected(at_seconds(1100.0)), Disconnection::Lost);
}

// Probe out of the charger's reach

/// Whether `frame` is a status frame in which the charger reports the probe out of its reach
/// (`docs/PROTOCOL.md` § 4.2, byte 0 = `01`).
fn marked_out_of_reach(frame: &Frame) -> bool {
    frame.characteristic == STATUS && frame.value[0] == 0x01
}

/// The frames of the out-of-reach recording, up to its disconnection, and the positions of the
/// first and the last frame that reports the probe out of reach.
fn out_of_reach_recording() -> (Vec<Frame>, usize, usize) {
    let frames: Vec<Frame> = recording(OUT_OF_REACH.0, OUT_OF_REACH.1)
        .into_iter()
        .map_while(|event| match event {
            Event::Frame(frame) => Some(frame),
            Event::Disconnected { .. } => None,
        })
        .collect();
    let first = frames.iter().position(marked_out_of_reach).unwrap();
    let last = frames.iter().rposition(marked_out_of_reach).unwrap();
    (frames, first, last)
}

#[test]
fn probe_out_of_the_chargers_reach() {
    let (frames, first, last) = out_of_reach_recording();
    let mut session = ThermomixSensor.open_session();
    for frame in &frames[..first] {
        feed(&mut session, frame).unwrap();
    }
    let before = *session.snapshot();
    let last_status = frames[..first].iter().rfind(|f| f.characteristic == STATUS).unwrap();
    for frame in &frames[first..=last] {
        feed(&mut session, frame).unwrap();
        if !marked_out_of_reach(frame) {
            continue;
        }
        let snapshot = session.snapshot();
        for kind in [ChannelKind::Core, ChannelKind::Ambient] {
            let channel = snapshot.channels.get(kind).unwrap();
            assert_eq!(channel.celsius, 23.5, "{kind:?}, t={}", frame.t);
            assert_eq!(channel.received_at, last_status.at(), "{kind:?}, t={}", frame.t);
        }
        assert_eq!(snapshot.signal_dbm, None, "t={}", frame.t);
        assert_eq!(snapshot.cook, before.cook, "t={}", frame.t);
    }
}

#[test]
fn probe_back_within_reach() {
    let (frames, _, last) = out_of_reach_recording();
    let next =
        last + 1 + frames[last + 1..].iter().position(|f| f.characteristic == STATUS).unwrap();
    let mut session = ThermomixSensor.open_session();
    for frame in &frames[..=next] {
        feed(&mut session, frame).unwrap();
    }
    let snapshot = session.snapshot();
    for kind in [ChannelKind::Core, ChannelKind::Ambient] {
        let channel = snapshot.channels.get(kind).unwrap();
        assert_eq!(channel.celsius, 20.1875, "{kind:?}");
        assert_eq!(channel.received_at, frames[next].at(), "{kind:?}");
    }
}

// expected.json

/// The values a key frame of `expected.json` decodes to. Each characteristic sets its own keys.
#[derive(Debug, Deserialize)]
#[serde(deny_unknown_fields)]
struct Expect {
    state: Option<String>,
    state_raw: Option<u8>,
    core_c: Option<f64>,
    ambient_c: Option<f64>,
    remaining_s: Option<u32>,
    cooking_elapsed_s: Option<u32>,
    /// Not in the model, since no client shows it: read from bytes 22-25 of the recorded frame
    /// (`docs/PROTOCOL.md` § 4.2).
    since_setup_s: Option<u32>,
    signal_dbm: Option<i8>,
    checksum_ok: Option<bool>,
    target_c: Option<f64>,
    probe: Option<String>,
}

impl Expect {
    /// Fails when a key outside `keys` is written: it belongs to another characteristic, and the
    /// test of this one would not compare it.
    fn only_keys(&self, keys: &[&str], context: &str) {
        let Self {
            state,
            state_raw,
            core_c,
            ambient_c,
            remaining_s,
            cooking_elapsed_s,
            since_setup_s,
            signal_dbm,
            checksum_ok,
            target_c,
            probe,
        } = self;
        let written = [
            ("state", state.is_some()),
            ("state_raw", state_raw.is_some()),
            ("core_c", core_c.is_some()),
            ("ambient_c", ambient_c.is_some()),
            ("remaining_s", remaining_s.is_some()),
            ("cooking_elapsed_s", cooking_elapsed_s.is_some()),
            ("since_setup_s", since_setup_s.is_some()),
            ("signal_dbm", signal_dbm.is_some()),
            ("checksum_ok", checksum_ok.is_some()),
            ("target_c", target_c.is_some()),
            ("probe", probe.is_some()),
        ];
        for (key, _) in written.into_iter().filter(|(_, is_written)| *is_written) {
            assert!(keys.contains(&key), "{context}: {key} belongs to another characteristic");
        }
    }
}

#[test]
fn key_frames_decode_to_their_expected_values() {
    let expected = expected_frames::<Expect>(PROBE);
    assert_eq!(expected.len(), 11);
    let mut recordings: BTreeMap<String, Vec<Event>> = BTreeMap::new();
    for entry in expected {
        let context = format!("{} t={} {}", entry.file, entry.frame.t, entry.frame.characteristic);
        let recorded =
            recordings.entry(entry.file.clone()).or_insert_with(|| recording(PROBE, &entry.file));
        assert!(
            recorded.contains(&Event::Frame(entry.frame.clone())),
            "{context}: not a frame of its recording, with these bytes at this time"
        );
        let snapshot = decode(&entry.frame);
        let e = &entry.expect;
        match entry.frame.characteristic.as_str() {
            STATUS => {
                e.only_keys(
                    &[
                        "state",
                        "core_c",
                        "ambient_c",
                        "remaining_s",
                        "cooking_elapsed_s",
                        "since_setup_s",
                        "signal_dbm",
                        "checksum_ok",
                    ],
                    &context,
                );
                let status = cook(&snapshot);
                let state = match e.state.as_deref() {
                    Some("idle") => CookState::Idle,
                    Some("target set") => CookState::TargetSet,
                    Some("cooking") => CookState::Cooking,
                    Some("target reached") => CookState::TargetReached,
                    other => panic!("{context}: state {other:?}"),
                };
                assert_eq!(status.state, state, "{context}");
                assert_eq!(Some(f64::from(core(&snapshot))), e.core_c, "{context}");
                assert_eq!(Some(f64::from(ambient(&snapshot))), e.ambient_c, "{context}");
                assert_eq!(status.remaining_seconds, e.remaining_s, "{context}");
                assert_eq!(status.elapsed_cooking_seconds, e.cooking_elapsed_s, "{context}");
                assert_eq!(snapshot.signal_dbm, e.signal_dbm, "{context}");
                let v = &entry.frame.value;
                assert_eq!(
                    Some(u32::from_le_bytes([v[22], v[23], v[24], v[25]])),
                    e.since_setup_s,
                    "{context}: time since the setup"
                );
                assert_eq!(
                    Some(crc16_xmodem(&v[..29]) == u16::from_le_bytes([v[29], v[30]])),
                    e.checksum_ok,
                    "{context}"
                );
            }
            "EstimatorCookSetup" => {
                e.only_keys(&["state_raw", "target_c"], &context);
                let state = match e.state_raw {
                    Some(0) => CookState::Idle,
                    Some(2) => CookState::Cooking,
                    Some(6) => CookState::TargetReached,
                    other => panic!("{context}: state {other:?}"),
                };
                assert_eq!(cook(&snapshot).state, state, "{context}");
                assert_eq!(cook(&snapshot).target_celsius.map(f64::from), e.target_c, "{context}");
            }
            "ProbeTemp" => {
                e.only_keys(&["core_c", "ambient_c"], &context);
                assert_eq!(Some(f64::from(core(&snapshot))), e.core_c, "{context}");
                assert_eq!(Some(f64::from(ambient(&snapshot))), e.ambient_c, "{context}");
            }
            "M+Battery" => {
                e.only_keys(&["probe"], &context);
                assert_eq!(e.probe.as_deref(), Some("docked"), "{context}");
                assert_eq!(snapshot.docked, Some(true), "{context}");
            }
            other => panic!("{context}: no expectation for {other}"),
        }
    }
}

// probe-model scenarios, with this driver

#[test]
fn rest_frame_becomes_core_and_ambient_channels() {
    let snapshot = decode(&rest_frame());
    let kinds: Vec<ChannelKind> = snapshot.channels.iter().map(|c| c.kind).collect();
    assert_eq!(kinds, [ChannelKind::Core, ChannelKind::Ambient]);
    for channel in snapshot.channels.iter() {
        assert_eq!(channel.received_at, at_seconds(1064.247));
    }
}

#[test]
fn ambient_is_measured_by_the_probe() {
    let snapshot = decode(&rest_frame());
    assert!(snapshot.channels.get(ChannelKind::Ambient).unwrap().measured_by_probe);
}

#[test]
fn no_estimate_yet_is_absent_never_zero() {
    let frame = first_status_in_state(COOK, 0x02);
    assert_eq!(&frame.value[10..14], &[0xff; 4]);
    assert_eq!(cook(&decode(&frame)).remaining_seconds, None);
}

#[test]
fn unknown_state_value_is_kept() {
    let mut frame = first_status_in_state(COOK, 0x02);
    frame.value[1] = 0x04;
    let crc = crc16_xmodem(&frame.value[..29]).to_le_bytes();
    frame.value[29..31].copy_from_slice(&crc);
    let status = cook(&decode(&frame));
    assert_eq!(status.state, CookState::Unknown { raw: 4 });
    assert_eq!(status.remaining_seconds, None);
}

#[test]
fn capabilities_leave_out_the_battery() {
    let declared: Vec<Capability> = ThermomixSensor.capabilities().iter().collect();
    assert_eq!(
        declared,
        [
            Capability::Core,
            Capability::Ambient,
            Capability::Target,
            Capability::RemainingTime,
            Capability::ElapsedTime,
            Capability::Signal,
        ]
    );
}

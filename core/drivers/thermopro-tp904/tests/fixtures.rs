//! The ThermoPro TP904 driver against the recorded fixtures: one test per scenario of the
//! `thermopro-tp904-driver` spec that a recording covers, and every key frame of `expected.json`.

#![expect(
    clippy::expect_used,
    clippy::indexing_slicing,
    clippy::panic,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_domain::driver::{Disconnection, Driver, FrameError, GattOperation, Session};
use rotisseur_domain::model::{Capability, ChannelKind, Snapshot};
use rotisseur_testkit::{
    Event, Frame, Scan, expected_frames, frames, recording, recording_fixtures, with_advertisement,
};
use rotisseur_thermopro_tp904::{ThermoproTp904, ThermoproTp904Session, characteristic};
use serde::Deserialize;

const PROBE: &str = "thermopro-tp904";
const ADVERTISEMENT: &str = "advertisement-tp904.json";
const LOGIN_TRIAL: &str = "2026-12-23-login-trial.jsonl";
const POWER_CYCLE: &str = "2026-12-23-power-cycle.jsonl";
const REPLY: &str = "fff2";

fn feed(session: &mut ThermoproTp904Session, frame: &Frame) -> Result<(), FrameError> {
    let uuid = characteristic::named(&frame.characteristic)
        .unwrap_or_else(|| panic!("unknown characteristic {}", frame.characteristic));
    session.on_frame(uuid, &frame.value, frame.at())
}

/// A fresh session after one frame.
fn decode(frame: &Frame) -> Snapshot {
    let mut session = ThermoproTp904.open_session();
    feed(&mut session, frame).unwrap();
    *session.snapshot()
}

/// The recording's first temperature frame: both probes plugged in.
fn temperatures() -> Frame {
    frames(PROBE, LOGIN_TRIAL, REPLY)
        .into_iter()
        .find(|frame| frame.value[0] == 0x30)
        .expect("a temperature frame")
}

/// `frame` with slot `slot` (1 to 6) set to `bytes`, and its checksum made right again.
fn with_slot(frame: &Frame, slot: usize, bytes: [u8; 2]) -> Frame {
    let mut value = frame.value.clone();
    let at = 5 + 2 * (slot - 1);
    value[at..at + 2].copy_from_slice(&bytes);
    let last = value.len() - 1;
    value[last] = value[..last].iter().fold(0_u8, |sum, byte| sum.wrapping_add(*byte));
    Frame { value, ..frame.clone() }
}

fn celsius(snapshot: &Snapshot, kind: ChannelKind) -> Option<f32> {
    snapshot.channels.get(kind).map(|channel| channel.celsius)
}

// Recorded frames, cut at their checksum

/// Every frame of every TP904 fixture ends at its checksum, and its checksum is right. A raw
/// notification is 20 bytes, and the bytes after the checksum may repeat the login written just
/// before: this keeps them out of the repository.
#[test]
fn every_recorded_frame_ends_at_its_checksum() {
    let recorded = recording_fixtures().into_iter().filter(|(probe, _)| probe == PROBE).flat_map(
        |(_, file)| {
            recording(PROBE, &file).into_iter().filter_map(move |event| match event {
                Event::Frame(frame) => Some((file.clone(), frame)),
                Event::Disconnected { .. } => None,
            })
        },
    );
    let key = expected_frames::<Expect>(PROBE).into_iter().map(|entry| (entry.file, entry.frame));
    let mut checked = 0;
    for (file, frame) in recorded.chain(key) {
        let context = format!("{file} t={} {}", frame.t, frame.characteristic);
        let value = &frame.value;
        assert!(value.len() >= 3, "{context}: {} bytes", value.len());
        assert_eq!(value.len(), usize::from(value[1]) + 3, "{context}: not cut at its checksum");
        let (body, checksum) = value.split_at(value.len() - 1);
        let sum = body.iter().fold(0_u8, |sum, byte| sum.wrapping_add(*byte));
        assert_eq!(sum, checksum[0], "{context}: wrong checksum");
        checked += 1;
    }
    assert!(checked > 150, "only {checked} frames checked");
}

#[test]
fn every_recorded_frame_decodes() {
    for file in [LOGIN_TRIAL, POWER_CYCLE] {
        let mut session = ThermoproTp904.open_session();
        for frame in frames(PROBE, file, REPLY) {
            feed(&mut session, &frame).unwrap_or_else(|e| panic!("{file} t={}: {e}", frame.t));
        }
    }
}

// Requirement "Login on connection"

#[test]
fn connection_script() {
    let script = ThermoproTp904.connection_script();
    let [GattOperation::Subscribe(reply), GattOperation::Write(command, login)] = script else {
        panic!("not a subscription then a write: {script:?}");
    };
    assert_eq!(
        (reply.service, reply.characteristic),
        (rotisseur_thermopro_tp904::SERVICE, characteristic::REPLY)
    );
    assert_eq!(
        (command.service, command.characteristic),
        (rotisseur_thermopro_tp904::SERVICE, characteristic::COMMAND)
    );
    let (body, checksum) = login.split_at(login.len() - 1);
    assert_eq!(body[0], 0x01, "the login command");
    assert_eq!(usize::from(body[1]), login.len() - 3, "its length byte");
    let sum = body.iter().fold(0_u8, |sum, byte| sum.wrapping_add(*byte));
    assert_eq!(sum, checksum[0], "its checksum");
}

#[test]
fn readings_after_the_login_alone() {
    let mut session = ThermoproTp904.open_session();
    let recorded = frames(PROBE, POWER_CYCLE, REPLY);
    for frame in &recorded {
        feed(&mut session, frame).unwrap_or_else(|e| panic!("t={}: {e}", frame.t));
    }
    let snapshot = session.snapshot();
    assert!(celsius(snapshot, ChannelKind::Core).is_some());
    assert!(celsius(snapshot, ChannelKind::Ambient).is_some());
    assert!(!snapshot.login_refused);
}

// Scenario "Both probes plugged in"

#[derive(Debug, Deserialize)]
#[serde(deny_unknown_fields)]
struct Expect {
    /// Probe 1; none for an empty slot.
    core_c: Option<f32>,
    /// Probe 2; none for an empty slot.
    ambient_c: Option<f32>,
}

#[test]
fn key_frames_decode_to_their_expected_values() {
    let expected = expected_frames::<Expect>(PROBE);
    assert_eq!(expected.len(), 4);
    for entry in expected {
        let context = format!("{} t={}", entry.file, entry.frame.t);
        assert!(
            recording(PROBE, &entry.file).contains(&Event::Frame(entry.frame.clone())),
            "{context}: not a frame of its recording, with these bytes at this time"
        );
        let snapshot = decode(&entry.frame);
        assert_eq!(celsius(&snapshot, ChannelKind::Core), entry.expect.core_c, "{context}");
        assert_eq!(celsius(&snapshot, ChannelKind::Ambient), entry.expect.ambient_c, "{context}");
        for channel in snapshot.channels.iter() {
            assert!(channel.measured_by_probe, "{context}");
            assert_eq!(channel.received_at, entry.frame.at(), "{context}");
        }
        assert_eq!(snapshot.channels.iter().count(), 2, "{context}: core and ambient only");
    }
}

/// A notification as the TP904 sends it, 20 bytes with left-over bytes after the checksum, decodes
/// as the frame cut at its checksum does.
#[test]
fn bytes_after_the_checksum_are_ignored() {
    let frame = temperatures();
    let mut value = frame.value.clone();
    value.resize(20, 0xA5);
    let raw = Frame { value, ..frame.clone() };
    assert_eq!(decode(&raw), decode(&frame));
}

// Damaged frames

#[test]
fn damaged_frame_leaves_the_snapshot_as_it_was() {
    let mut session = ThermoproTp904.open_session();
    let frame = temperatures();
    feed(&mut session, &frame).unwrap();
    let before = *session.snapshot();

    let mut bad_checksum = with_slot(&frame, 1, [0x02, 0x50]);
    let last = bad_checksum.value.len() - 1;
    bad_checksum.value[last] ^= 0x01;
    assert_eq!(feed(&mut session, &bad_checksum), Err(FrameError::BadChecksum));

    let truncated = Frame { value: frame.value[..10].to_vec(), ..frame.clone() };
    assert_eq!(
        feed(&mut session, &truncated),
        Err(FrameError::WrongLength { expected: 18, actual: 10 })
    );
    assert!(feed(&mut session, &Frame { value: vec![0x30], ..frame }).is_err());
    assert_eq!(*session.snapshot(), before);
}

#[test]
fn frames_of_another_characteristic_are_ignored() {
    let mut session = ThermoproTp904.open_session();
    let frame = Frame { characteristic: "fff1".into(), ..temperatures() };
    feed(&mut session, &frame).unwrap();
    assert_eq!(session.snapshot().channels.iter().count(), 0);
}

// Requirement "Probe not plugged in". No recording has a probe unplugged yet: these frames are
// the recorded one with a slot emptied as slots 3 to 6 are, until a recording replaces them.

#[test]
fn only_probe_1_plugged_in() {
    let snapshot = decode(&with_slot(&temperatures(), 2, [0xFF, 0xFF]));
    assert_eq!(celsius(&snapshot, ChannelKind::Core), Some(18.9));
    assert_eq!(snapshot.channels.get(ChannelKind::Ambient), None);
}

#[test]
fn no_probe_plugged_in() {
    let frame = with_slot(&with_slot(&temperatures(), 1, [0xFF, 0xFF]), 2, [0xFF, 0xFF]);
    let snapshot = decode(&frame);
    // No channel measured by the probe: the link state does not count it as heard.
    assert_eq!(snapshot.channels.iter().count(), 0);
}

#[test]
fn an_unplugged_probe_loses_its_channel() {
    let mut session = ThermoproTp904.open_session();
    let frame = temperatures();
    feed(&mut session, &frame).unwrap();
    feed(&mut session, &with_slot(&frame, 2, [0xFF, 0xFF])).unwrap();
    assert_eq!(session.snapshot().channels.get(ChannelKind::Ambient), None);
    assert!(session.snapshot().channels.get(ChannelKind::Core).is_some());
}

#[test]
fn a_slot_that_is_not_decimal_is_left_empty() {
    let snapshot = decode(&with_slot(&temperatures(), 1, [0x01, 0x8A]));
    assert_eq!(snapshot.channels.get(ChannelKind::Core), None);
    assert_eq!(celsius(&snapshot, ChannelKind::Ambient), Some(18.9));
}

// Requirement "TP904 capabilities"

#[test]
fn declared_capabilities() {
    let capabilities: Vec<_> = ThermoproTp904.capabilities().iter().collect();
    assert_eq!(capabilities, [Capability::Core, Capability::Ambient]);
}

// Requirement "Discovery by name"

#[test]
fn tp904_advertising_packet_alone() {
    with_advertisement(PROBE, ADVERTISEMENT, Scan::Passive, |advertisement| {
        assert!(ThermoproTp904.discovery_filter().matches(advertisement));
    });
}

#[test]
fn tp904_with_its_scan_response() {
    with_advertisement(PROBE, ADVERTISEMENT, Scan::Active, |advertisement| {
        assert!(ThermoproTp904.discovery_filter().matches(advertisement));
    });
}

// Requirement "End of the TP904's link"

#[test]
fn connection_ended() {
    let mut session = ThermoproTp904.open_session();
    let frame = temperatures();
    feed(&mut session, &frame).unwrap();
    assert_eq!(session.on_disconnected(frame.at()), Disconnection::Lost);
}

// Requirement "Login refused"

/// The recorded answer to the login, `01 02 0A 26 33`.
fn login_accepted() -> Frame {
    frames(PROBE, POWER_CYCLE, REPLY)
        .into_iter()
        .find(|frame| frame.value[0] == 0x01)
        .expect("the answer to the login")
}

/// The answer the README documents to a refused login, `01 02 0F 26 38`. No fixture holds it: it
/// was recorded for a login of nine zero bytes, which no driver writes.
fn login_refused() -> Frame {
    Frame { value: vec![0x01, 0x02, 0x0F, 0x26, 0x38], ..login_accepted() }
}

#[test]
fn an_accepted_login_is_not_refused() {
    let accepted = login_accepted();
    assert_eq!(accepted.value, [0x01, 0x02, 0x0A, 0x26, 0x33]);
    assert!(!decode(&accepted).login_refused);
}

#[test]
fn a_refused_login_is_reported() {
    let mut session = ThermoproTp904.open_session();
    let refused = login_refused();
    feed(&mut session, &refused).unwrap();
    assert!(session.snapshot().login_refused);
    assert_eq!(session.snapshot().channels.iter().count(), 0);
    assert_eq!(session.on_disconnected(refused.at()), Disconnection::LoginRefused);
}

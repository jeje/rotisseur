//! Test support: the recorded fixtures of `probes/<probe>/fixtures/`, read as the tests need them.
//! Tests only: it uses the standard library, and stops the test on a malformed fixture with a
//! message that names the file.

#![expect(
    clippy::missing_panics_doc,
    clippy::panic,
    reason = "test support: a malformed fixture stops the test, which is the only useful outcome"
)]

use std::collections::BTreeMap;
use std::fs;
use std::path::{Path, PathBuf};

use rotisseur_driver::{Advertisement, ManufacturerData, Uuid};
use rotisseur_model::Timestamp;
use serde::Deserialize;
use serde::de::{DeserializeOwned, IgnoredAny};

/// The fixtures folder of `probe`, such as `thermomix-sensor`.
#[must_use]
pub fn fixtures_dir(probe: &str) -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../../probes").join(probe).join("fixtures")
}

/// A time of a recording, in seconds from its start, as a timestamp on the test clock.
#[must_use]
pub fn at_seconds(t: f64) -> Timestamp {
    assert!(t >= 0.0, "recording times are not negative");
    #[expect(
        clippy::cast_possible_truncation,
        clippy::cast_sign_loss,
        reason = "recording times are not negative and have millisecond precision"
    )]
    let millis = (t * 1000.0).round() as u64;
    Timestamp::from_millis(millis)
}

/// Bytes from hexadecimal text: hexadecimal digits only, two per byte.
#[must_use]
pub fn hex(text: &str) -> Vec<u8> {
    assert!(
        text.len().is_multiple_of(2) && text.bytes().all(|b| b.is_ascii_hexdigit()),
        "not hexadecimal, two digits per byte: {text}"
    );
    (0..text.len())
        .step_by(2)
        .map(|i| {
            text.get(i..i + 2)
                .and_then(|byte| u8::from_str_radix(byte, 16).ok())
                .unwrap_or_else(|| panic!("not hexadecimal: {text}"))
        })
        .collect()
}

/// One frame of a recording.
#[derive(Debug, Clone, PartialEq)]
pub struct Frame {
    /// Seconds from the start of the recording.
    pub t: f64,
    /// The characteristic's name, as in the probe's protocol document.
    pub characteristic: String,
    /// The frame's bytes.
    pub value: Vec<u8>,
}

impl Frame {
    /// When the frame was received, on the test clock.
    #[must_use]
    pub fn at(&self) -> Timestamp {
        at_seconds(self.t)
    }
}

/// One line of a recording.
#[derive(Debug, Clone, PartialEq)]
pub enum Event {
    /// A frame, notified or read.
    Frame(Frame),
    /// The charger closed the link.
    Disconnected {
        /// Seconds from the start of the recording.
        t: f64,
    },
}

/// One line of a recording file: a frame, or an event without bytes.
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct RecordedLine {
    t: f64,
    event: Option<RecordedEvent>,
    #[serde(rename = "char")]
    characteristic: Option<String>,
    hex: Option<String>,
}

#[derive(Deserialize)]
#[serde(rename_all = "lowercase")]
enum RecordedEvent {
    Disconnected,
}

fn read(path: &Path) -> String {
    fs::read_to_string(path).unwrap_or_else(|e| panic!("{}: {e}", path.display()))
}

/// Every line of a recording, in order.
#[must_use]
pub fn recording(probe: &str, file: &str) -> Vec<Event> {
    let path = fixtures_dir(probe).join(file);
    read(&path)
        .lines()
        .enumerate()
        .map(|(index, line)| {
            let context = format!("{}:{}", path.display(), index + 1);
            let line: RecordedLine =
                serde_json::from_str(line).unwrap_or_else(|e| panic!("{context}: {e}"));
            match line {
                RecordedLine {
                    t,
                    event: Some(RecordedEvent::Disconnected),
                    characteristic: None,
                    hex: None,
                } => Event::Disconnected { t },
                RecordedLine {
                    t,
                    event: None,
                    characteristic: Some(characteristic),
                    hex: Some(h),
                } => Event::Frame(Frame { t, characteristic, value: hex(&h) }),
                _ => panic!("{context}: a line is either an event or a frame with its bytes"),
            }
        })
        .collect()
}

/// The frames of a recording from one characteristic.
#[must_use]
pub fn frames(probe: &str, file: &str, characteristic: &str) -> Vec<Frame> {
    recording(probe, file)
        .into_iter()
        .filter_map(|e| match e {
            Event::Frame(f) if f.characteristic == characteristic => Some(f),
            Event::Frame(_) | Event::Disconnected { .. } => None,
        })
        .collect()
}

/// A JSON fixture file, read as `T`.
#[must_use]
pub fn json<T: DeserializeOwned>(probe: &str, file: &str) -> T {
    let path = fixtures_dir(probe).join(file);
    serde_json::from_str(&read(&path)).unwrap_or_else(|e| panic!("{}: {e}", path.display()))
}

/// A key frame of `expected.json`, with the values it must decode to.
#[derive(Debug, Clone)]
pub struct ExpectedFrame<E> {
    /// The recording the frame comes from.
    pub file: String,
    /// The frame.
    pub frame: Frame,
    /// The values it must decode to, in the form the probe's tests define.
    pub expect: E,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct ExpectedFile<E> {
    frames: Vec<ExpectedEntry<E>>,
    /// For people.
    #[serde(rename = "note")]
    _note: Option<IgnoredAny>,
}

/// One key frame as written.
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct ExpectedEntry<E> {
    file: String,
    t: f64,
    #[serde(rename = "char")]
    characteristic: String,
    hex: String,
    expect: E,
    /// For people.
    #[serde(rename = "why")]
    _why: Option<IgnoredAny>,
}

/// Every key frame of `expected.json`, its expected values read as `E`.
#[must_use]
pub fn expected_frames<E: DeserializeOwned>(probe: &str) -> Vec<ExpectedFrame<E>> {
    json::<ExpectedFile<E>>(probe, "expected.json")
        .frames
        .into_iter()
        .map(|entry| ExpectedFrame {
            file: entry.file,
            frame: Frame {
                t: entry.t,
                characteristic: entry.characteristic,
                value: hex(&entry.hex),
            },
            expect: entry.expect,
        })
        .collect()
}

/// An advertisement fixture. The service UUIDs and the manufacturer data are always written, empty
/// when the device advertises none, so that a misspelt key fails the test instead of reading as
/// empty.
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct AdvertisementFile {
    name: Option<String>,
    service_uuids: Vec<String>,
    /// Company identifiers such as `0x086E`, to the bytes after them.
    manufacturer_data: BTreeMap<String, String>,
    /// For people.
    #[serde(rename = "note")]
    _note: Option<IgnoredAny>,
}

/// Runs `test` on a recorded or synthetic advertisement of `file`.
pub fn with_advertisement<R>(
    probe: &str,
    file: &str,
    test: impl FnOnce(&Advertisement<'_>) -> R,
) -> R {
    let fixture: AdvertisementFile = json(probe, file);
    let uuids: Vec<Uuid> = fixture
        .service_uuids
        .iter()
        .map(|text| {
            let uuid = Uuid::try_parse(text).unwrap_or_else(|e| panic!("{file}: {text}: {e}"));
            assert_eq!(uuid.to_string(), *text, "{file}: a UUID is written lowercase, 8-4-4-4-12");
            uuid
        })
        .collect();
    let data: Vec<(u16, Vec<u8>)> = fixture
        .manufacturer_data
        .iter()
        .map(|(id, bytes)| {
            let company_id = id
                .strip_prefix("0x")
                .and_then(|digits| u16::from_str_radix(digits, 16).ok())
                .unwrap_or_else(|| panic!("{file}: company identifier {id}"));
            (company_id, hex(bytes))
        })
        .collect();
    let manufacturer_data: Vec<ManufacturerData<'_>> = data
        .iter()
        .map(|(company_id, data)| ManufacturerData { company_id: *company_id, data })
        .collect();
    test(&Advertisement {
        local_name: fixture.name.as_deref(),
        service_uuids: &uuids,
        manufacturer_data: &manufacturer_data,
    })
}

//! Test support: the recorded fixtures of `probes/<probe>/fixtures/`, read as the tests need them.
//! Tests only: it uses the standard library, and stops the test on a malformed fixture with a
//! message that names the file.

#![expect(
    clippy::missing_panics_doc,
    clippy::panic,
    reason = "test support: a malformed fixture stops the test, which is the only useful outcome"
)]

use core::iter;
use std::collections::BTreeMap;
use std::fs;
use std::path::{Path, PathBuf};

use rotisseur_domain::driver::{Advertisement, ManufacturerData, Uuid};
use rotisseur_domain::model::Timestamp;
use serde::Deserialize;
use serde::de::{DeserializeOwned, IgnoredAny};

fn probes_dir() -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../../probes")
}

/// The fixtures folder of `probe`, such as `thermomix-sensor`.
#[must_use]
pub fn fixtures_dir(probe: &str) -> PathBuf {
    probes_dir().join(probe).join("fixtures")
}

/// The protocol document of `probe`: the `README.md` of its folder.
///
/// # Panics
///
/// When the folder has no readable `README.md`.
#[must_use]
pub fn protocol_document(probe: &str) -> String {
    let path = probes_dir().join(probe).join("README.md");
    fs::read_to_string(&path).unwrap_or_else(|e| panic!("{}: {e}", path.display()))
}

/// The names of the entries of `dir` that `keep` accepts, sorted.
fn entries(dir: &Path, keep: impl Fn(&fs::DirEntry) -> bool) -> Vec<String> {
    let mut names: Vec<String> = fs::read_dir(dir)
        .unwrap_or_else(|e| panic!("{}: {e}", dir.display()))
        .map(|entry| entry.unwrap_or_else(|e| panic!("{}: {e}", dir.display())))
        .filter(|entry| keep(entry))
        .map(|entry| {
            entry
                .file_name()
                .into_string()
                .unwrap_or_else(|name| panic!("{}: {} is not UTF-8", dir.display(), name.display()))
        })
        .collect();
    names.sort();
    names
}

/// The folders under `probes/`, one per probe, sorted, hidden ones left out. A probe's driver key
/// names its folder.
#[must_use]
pub fn probe_folders() -> Vec<String> {
    entries(&probes_dir(), |entry| {
        entry.path().is_dir() && !entry.file_name().to_string_lossy().starts_with('.')
    })
}

/// Every advertisement fixture under `probes/`, as its probe folder and its file name, sorted. A
/// probe folder without fixtures has none.
///
/// # Panics
///
/// When an entry named `advertisement-…` is not a `.json` file, so that no misnamed fixture
/// escapes the tests.
#[must_use]
pub fn advertisement_fixtures() -> Vec<(String, String)> {
    probe_folders()
        .into_iter()
        .filter(|probe| fixtures_dir(probe).is_dir())
        .flat_map(|probe| {
            let dir = fixtures_dir(&probe);
            let files = entries(&dir, |entry| {
                entry.file_name().to_string_lossy().starts_with("advertisement-")
            });
            for file in &files {
                let path = dir.join(file);
                assert!(
                    path.is_file() && path.extension().is_some_and(|ext| ext == "json"),
                    "{probe}/fixtures/{file}: an advertisement fixture is a .json file"
                );
            }
            files.into_iter().map(move |file| (probe.clone(), file))
        })
        .collect()
}

/// Every recording under `probes/`, the `.jsonl` files, as its probe folder and its file name,
/// sorted. A probe folder without fixtures has none.
#[must_use]
pub fn recording_fixtures() -> Vec<(String, String)> {
    probe_folders()
        .into_iter()
        .filter(|probe| fixtures_dir(probe).is_dir())
        .flat_map(|probe| {
            let files = entries(&fixtures_dir(&probe), |entry| {
                entry.path().extension().is_some_and(|ext| ext == "jsonl")
            });
            files.into_iter().map(move |file| (probe.clone(), file))
        })
        .collect()
}

/// The recording in which the probe leaves its charger's reach, as its probe folder and its file
/// name. Every other recording under `probes/` keeps the probe within reach throughout.
pub const OUT_OF_REACH: (&str, &str) = ("thermomix-sensor", "2026-12-18-out-of-reach.jsonl");

/// Every recording of [`recording_fixtures`] in which the probe stays within reach:
/// [`OUT_OF_REACH`] left out.
///
/// # Panics
///
/// When [`OUT_OF_REACH`] is missing, so that a renamed one is not taken for a recording within
/// reach.
#[must_use]
pub fn recordings_within_reach() -> Vec<(String, String)> {
    let (probe, file) = OUT_OF_REACH;
    let mut all = recording_fixtures();
    let before = all.len();
    all.retain(|(p, f)| (p.as_str(), f.as_str()) != OUT_OF_REACH);
    assert!(all.len() < before, "{probe}/fixtures/{file}: named out of reach, but not recorded");
    all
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

/// Which packets of an advertisement a test receives.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Scan {
    /// The advertising packet alone, as a passive scanner receives it.
    Passive,
    /// The advertising packet and the scan response merged, as an active scanner receives them.
    Active,
}

impl Scan {
    /// Both kinds of scan.
    pub const ALL: [Self; 2] = [Self::Passive, Self::Active];
}

/// An advertisement fixture as written: the advertising packet, and the scan response unless the
/// probe sends none.
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct AdvertisementFile {
    advertising: PacketFile,
    scan_response: Option<PacketFile>,
    /// For people.
    #[serde(rename = "note")]
    _note: Option<IgnoredAny>,
}

/// One packet as written. A field the packet does not carry is left out: a misspelt key is an
/// unknown field, which fails the test instead of reading as empty.
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct PacketFile {
    name: Option<String>,
    #[serde(default)]
    service_uuids: Vec<String>,
    /// Company identifiers, `0x` and four uppercase hexadecimal digits such as `0x086E`, to the
    /// bytes after them.
    #[serde(default)]
    manufacturer_data: BTreeMap<String, String>,
}

/// One packet, parsed.
#[derive(Debug, Clone)]
struct Packet {
    name: Option<String>,
    service_uuids: Vec<Uuid>,
    manufacturer_data: Vec<(u16, Vec<u8>)>,
}

impl Packet {
    fn parse(source: &str, packet: PacketFile) -> Self {
        let service_uuids = packet
            .service_uuids
            .iter()
            .map(|text| {
                let uuid =
                    Uuid::try_parse(text).unwrap_or_else(|e| panic!("{source}: {text}: {e}"));
                assert_eq!(
                    uuid.to_string(),
                    *text,
                    "{source}: a UUID is written lowercase, 8-4-4-4-12"
                );
                uuid
            })
            .collect();
        let manufacturer_data = packet
            .manufacturer_data
            .iter()
            .map(|(id, bytes)| (company_id(source, id), hex(bytes)))
            .collect();
        Self { name: packet.name, service_uuids, manufacturer_data }
    }
}

/// A company identifier as written: `0x` and four uppercase hexadecimal digits, such as `0x086E`.
fn company_id(source: &str, text: &str) -> u16 {
    text.strip_prefix("0x")
        .filter(|digits| digits.len() == 4)
        .filter(|digits| digits.bytes().all(|b| b.is_ascii_digit() || (b'A'..=b'F').contains(&b)))
        .and_then(|digits| u16::from_str_radix(digits, 16).ok())
        .unwrap_or_else(|| {
            panic!("{source}: company identifier {text}, not 0x and four uppercase digits")
        })
}

/// A recorded or synthetic advertisement: its advertising packet, and its scan response unless the
/// probe sends none.
#[derive(Debug, Clone)]
pub struct AdvertisementFixture {
    advertising: Packet,
    scan_response: Option<Packet>,
}

impl AdvertisementFixture {
    /// The advertisement fixture `file` of `probe`.
    #[must_use]
    pub fn read(probe: &str, file: &str) -> Self {
        let path = fixtures_dir(probe).join(file);
        Self::parse(&path.display().to_string(), &read(&path))
    }

    /// An advertisement fixture from its JSON text; `source` names it in failure messages.
    #[must_use]
    pub fn parse(source: &str, text: &str) -> Self {
        let file: AdvertisementFile =
            serde_json::from_str(text).unwrap_or_else(|e| panic!("{source}: {e}"));
        let advertising = Packet::parse(source, file.advertising);
        let scan_response = file.scan_response.map(|packet| Packet::parse(source, packet));
        // Scanners differ in which copy they keep of a field both packets carry, so a fixture with
        // one would make the tests depend on the platform.
        if let Some(response) = &scan_response {
            assert!(
                advertising.name.is_none() || response.name.is_none(),
                "{source}: a name in both packets, and which one a scanner keeps is not defined"
            );
            assert!(
                advertising.manufacturer_data.iter().all(|(id, _)| {
                    response.manufacturer_data.iter().all(|(other, _)| other != id)
                }),
                "{source}: manufacturer data of one company in both packets, and which one a \
                 scanner keeps is not defined"
            );
        }
        Self { advertising, scan_response }
    }

    /// Runs `test` on what `scan` receives of this advertisement. Merged packets keep the name of
    /// whichever packet holds one, and join their services and manufacturer data.
    pub fn with<R>(&self, scan: Scan, test: impl FnOnce(&Advertisement<'_>) -> R) -> R {
        let scan_response = match scan {
            Scan::Passive => None,
            Scan::Active => self.scan_response.as_ref(),
        };
        let packets: Vec<&Packet> = iter::once(&self.advertising).chain(scan_response).collect();
        let local_name = packets.iter().find_map(|packet| packet.name.as_deref());
        let service_uuids: Vec<Uuid> =
            packets.iter().flat_map(|packet| packet.service_uuids.iter().copied()).collect();
        let manufacturer_data: Vec<ManufacturerData<'_>> = packets
            .iter()
            .flat_map(|packet| packet.manufacturer_data.iter())
            .map(|(company_id, data)| ManufacturerData { company_id: *company_id, data })
            .collect();
        test(&Advertisement {
            local_name,
            service_uuids: &service_uuids,
            manufacturer_data: &manufacturer_data,
        })
    }
}

impl AdvertisementFixture {
    /// The advertising packet as a Bluetooth controller receives it, for a board that hands the
    /// core raw bytes: the flags a connectable device sends, then the complete local name, each
    /// service UUID in its shortest form, and each manufacturer data entry, as AD structures.
    #[must_use]
    pub fn advertising_bytes(&self) -> Vec<u8> {
        self.advertising.bytes()
    }
}

impl Packet {
    fn bytes(&self) -> Vec<u8> {
        // LE General Discoverable Mode, BR/EDR not supported.
        let mut bytes = vec![2, 0x01, 0x06];
        let mut push = |kind: u8, data: &[u8]| {
            let length = u8::try_from(data.len() + 1).unwrap_or_else(|_| panic!("AD too long"));
            bytes.push(length);
            bytes.push(kind);
            bytes.extend_from_slice(data);
        };
        if let Some(name) = &self.name {
            push(0x09, name.as_bytes());
        }
        let base = Uuid::from_u128(0x0000_0000_0000_1000_8000_0080_5f9b_34fb);
        for uuid in &self.service_uuids {
            let bits = uuid.as_u128();
            let short = u16::try_from(bits >> 96)
                .ok()
                .filter(|_| Uuid::from_u128(bits & !(0xFFFF_FFFF_u128 << 96)) == base);
            match short {
                Some(short) => push(0x03, &short.to_le_bytes()),
                None => push(0x07, &bits.to_le_bytes()),
            }
        }
        for (company_id, data) in &self.manufacturer_data {
            let mut entry = company_id.to_le_bytes().to_vec();
            entry.extend_from_slice(data);
            push(0xFF, &entry);
        }
        bytes
    }
}

/// Runs `test` on what `scan` receives of the advertisement fixture `file` of `probe`.
pub fn with_advertisement<R>(
    probe: &str,
    file: &str,
    scan: Scan,
    test: impl FnOnce(&Advertisement<'_>) -> R,
) -> R {
    AdvertisementFixture::read(probe, file).with(scan, test)
}

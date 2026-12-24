//! The `probe-drivers` scenarios, across every driver.

#![expect(
    clippy::indexing_slicing,
    clippy::panic,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use std::collections::BTreeSet;

use rotisseur_core::driver::{
    Advertisement, DiscoveryCondition, Driver, GattOperation, Session, Uuid,
};
use rotisseur_core::model::{Snapshot, Timestamp};
use rotisseur_core::thermomix_sensor::characteristic;
use rotisseur_core::{DRIVERS, claimant};
use rotisseur_testkit::{
    Event, Frame, Scan, advertisement_fixtures, frames, probe_folders, protocol_document,
    recording, recording_fixtures, recordings_within_reach, with_advertisement,
};

/// The synthetic advertisements of devices that are no probe, as their folder and their file. No
/// driver claims them. Every other advertisement under `probes/` was recorded from its folder's
/// probe.
const UNRELATED: [(&str, &str); 1] = [("thermomix-sensor", "advertisement-unrelated.json")];

/// Every driver key ever registered, never removed, so that a saved probe finds its driver again
/// and no other driver takes its key: a new driver's key is added here on purpose.
const KEYS: [&str; 2] = ["thermomix-sensor", "thermopro-tp904"];

/// The keys of [`KEYS`] whose driver was removed. None is registered again.
const RETIRED: [&str; 0] = [];

/// The keys of the drivers whose discovery filter matches `advertisement`.
fn claiming(advertisement: &Advertisement<'_>) -> Vec<&'static str> {
    DRIVERS
        .iter()
        .filter(|driver| driver.discovery_filter().matches(advertisement))
        .map(Driver::key)
        .collect()
}

/// The key of the driver that claims `file` of `probe`: the probe's own driver, if it has one,
/// unless the advertisement is unrelated.
fn owner(probe: &str, file: &str) -> Option<&'static str> {
    if UNRELATED.iter().any(|&(folder, name)| folder == probe && name == file) {
        return None;
    }
    DRIVERS.iter().map(Driver::key).find(|key| *key == probe)
}

/// The recorded advertisements of the probe of the driver `key`, as their files.
fn recorded(key: &str) -> Vec<String> {
    advertisement_fixtures()
        .into_iter()
        .filter(|(probe, file)| owner(probe, file) == Some(key))
        .map(|(_, file)| file)
        .collect()
}

/// Checks that the driver of `probe`, and no other, claims what `scan` receives of `file`.
fn claimed_by_its_driver_alone(probe: &str, file: &str, scan: Scan) {
    with_advertisement(probe, file, scan, |advertisement| {
        assert_eq!(claiming(advertisement), [probe], "{probe}/{file}, {scan:?} scan");
        assert_eq!(claimant(advertisement).map(|driver| driver.key()), Some(probe));
    });
}

// Discovery filter

#[test]
fn every_driver_has_a_recorded_advertisement() {
    for driver in DRIVERS {
        let key = driver.key();
        assert!(!recorded(key).is_empty(), "{key}: no recorded advertisement under probes/{key}/");
    }
}

#[test]
fn supported_probe_found() {
    for driver in DRIVERS {
        for file in recorded(driver.key()) {
            claimed_by_its_driver_alone(driver.key(), &file, Scan::Active);
        }
    }
}

#[test]
fn unrelated_device_ignored() {
    for (probe, file) in UNRELATED {
        for scan in Scan::ALL {
            with_advertisement(probe, file, scan, |advertisement| {
                assert_eq!(
                    claiming(advertisement),
                    [] as [&str; 0],
                    "{probe}/{file}, {scan:?} scan"
                );
                assert!(claimant(advertisement).is_none());
            });
        }
    }
}

/// Every recorded probe has a driver now: a probe without one is each recorded probe as the other
/// drivers see it. The recorded probes that still have none are checked against every driver.
#[test]
fn probe_without_a_driver_ignored() {
    let mut checked = 0;
    for (probe, file) in advertisement_fixtures() {
        if UNRELATED.iter().any(|&(folder, name)| folder == probe && name == file) {
            continue;
        }
        for scan in Scan::ALL {
            with_advertisement(&probe, &file, scan, |advertisement| {
                let others: Vec<_> =
                    claiming(advertisement).into_iter().filter(|key| *key != probe).collect();
                assert_eq!(others, [] as [&str; 0], "{probe}/{file}, {scan:?} scan");
            });
            checked += 1;
        }
    }
    assert!(checked > 0, "no recorded probe advertisement");
}

#[test]
fn well_formed_filters() {
    for driver in DRIVERS {
        let filter = driver.discovery_filter();
        assert!(!filter.rules.is_empty(), "{}: a filter without rules", driver.key());
        for rule in filter.rules {
            assert!(!rule.conditions.is_empty(), "{}: a rule without conditions", driver.key());
            let names =
                rule.conditions.iter().filter(|c| matches!(c, DiscoveryCondition::LocalName(_)));
            let services =
                rule.conditions.iter().filter(|c| matches!(c, DiscoveryCondition::Service(_)));
            assert!(
                names.count() <= 1 && services.count() <= 1,
                "{}: a rule with two names or two services, which no system scan filter holds",
                driver.key()
            );
        }
    }
}

// Recognised from the advertising packet alone

#[test]
fn advertising_packet_alone() {
    for driver in DRIVERS {
        for file in recorded(driver.key()) {
            claimed_by_its_driver_alone(driver.key(), &file, Scan::Passive);
        }
    }
}

// Filters never overlap

#[test]
fn every_recorded_advertisement() {
    for (probe, file) in &advertisement_fixtures() {
        let expected: Vec<&str> = owner(probe, file).into_iter().collect();
        for scan in Scan::ALL {
            with_advertisement(probe, file, scan, |advertisement| {
                assert_eq!(claiming(advertisement), expected, "{probe}/{file}, {scan:?} scan");
            });
        }
    }
}

// Stable driver key

#[test]
fn keys_match_the_probe_folders() {
    let folders = probe_folders();
    let keys: BTreeSet<&str> = DRIVERS.iter().map(Driver::key).collect();
    assert_eq!(keys.len(), DRIVERS.len(), "two drivers share a key");
    for key in keys {
        assert!(folders.iter().any(|folder| folder == key), "{key}: no folder under probes/");
    }
}

#[test]
fn key_names_are_the_keys() {
    // The firmware reads the key as a C string.
    for driver in DRIVERS {
        assert_eq!(driver.key_name().to_str(), Ok(driver.key()));
    }
}

#[test]
fn keys_are_kebab_case() {
    for driver in DRIVERS {
        let key = driver.key();
        assert!(
            key.split('-').all(|word| !word.is_empty()
                && word.bytes().all(|b| b.is_ascii_lowercase() || b.is_ascii_digit())),
            "{key}: not kebab-case"
        );
    }
}

#[test]
fn keys_are_frozen() {
    let frozen = BTreeSet::from(KEYS);
    assert_eq!(frozen.len(), KEYS.len(), "a key recorded twice");
    for key in DRIVERS.iter().map(Driver::key) {
        assert!(frozen.contains(key), "{key}: not recorded in KEYS");
        assert!(!RETIRED.contains(&key), "{key}: retired, and given again");
    }
    for key in KEYS {
        assert!(
            DRIVERS.iter().any(|driver| driver.key() == key) || RETIRED.contains(&key),
            "{key}: no driver has it, and it is not retired"
        );
    }
    for key in RETIRED {
        assert!(frozen.contains(key), "{key}: retired, but not recorded in KEYS");
    }
}

// Documented writes only

/// `bytes` as a protocol document writes a frame: uppercase hexadecimal bytes, one space apart,
/// in a code span.
fn documented_frame(bytes: &[u8]) -> String {
    let hex: Vec<String> = bytes.iter().map(|byte| format!("{byte:02X}")).collect();
    format!("`{}`", hex.join(" "))
}

#[test]
fn connection_script_audit() {
    for driver in DRIVERS {
        let script = driver.connection_script();
        assert_ne!(script.len(), 0, "{}", driver.name());
        let document = protocol_document(driver.key());
        for operation in script {
            if let GattOperation::Write(id, bytes) = operation {
                let frame = documented_frame(bytes);
                assert!(
                    !bytes.is_empty() && document.contains(&frame),
                    "{}: {frame} is not a frame of probes/{}/README.md",
                    driver.name(),
                    driver.key()
                );
                assert!(
                    document.contains(&id.characteristic.to_string()),
                    "{}: {} is not named in probes/{}/README.md",
                    driver.name(),
                    id.characteristic,
                    driver.key()
                );
            }
        }
    }
}

// Characteristic names

#[test]
fn characteristics_a_driver_uses() {
    for driver in DRIVERS {
        let key = driver.key();
        let names = driver.characteristic_names();
        let uuids: BTreeSet<Uuid> = names.iter().map(|(_, uuid)| *uuid).collect();
        let distinct: BTreeSet<&str> = names.iter().map(|(name, _)| *name).collect();
        assert_eq!(uuids.len(), names.len(), "{key}: a characteristic named twice");
        assert_eq!(distinct.len(), names.len(), "{key}: a name given twice");
        for name in distinct {
            assert!(
                !name.is_empty() && name.chars().all(|c| c != '"' && c != '\\' && !c.is_control()),
                "{key}: {name:?} needs escaping in JSON"
            );
        }
        for operation in driver.connection_script() {
            let (GattOperation::Read(id)
            | GattOperation::Subscribe(id)
            | GattOperation::Write(id, _)) = operation;
            assert!(uuids.contains(&id.characteristic), "{key}: {operation:?} unnamed");
        }
    }
}

#[test]
fn names_of_the_recordings() {
    let mut frames_named = 0;
    for (probe, file) in recording_fixtures() {
        for event in recording(&probe, &file) {
            if let Event::Frame(frame) = event {
                let _ = named_characteristic(&probe, &frame.characteristic);
                frames_named += 1;
            }
        }
    }
    assert!(frames_named > 0, "no recorded frame");
}

#[test]
fn read_only_probe() {
    let sensor = DRIVERS.iter().find(|driver| driver.key() == "thermomix-sensor").unwrap();
    for operation in sensor.connection_script() {
        assert!(
            matches!(operation, GattOperation::Read(_) | GattOperation::Subscribe(_)),
            "{operation:?}"
        );
    }
}

// Session from the scan

#[test]
fn session_from_the_scan() {
    let statuses = frames("thermomix-sensor", "2026-12-16-tm7-cook.jsonl", "EstimatorCookStatus");
    let status = &statuses[200];
    with_advertisement(
        "thermomix-sensor",
        "advertisement-charger.json",
        Scan::Passive,
        |advertisement| {
            let mut session = claimant(advertisement).unwrap().open_session();
            let uuid = characteristic::ESTIMATOR_COOK_STATUS;
            session.on_frame(uuid, &status.value, status.at()).unwrap();
            assert!(session.snapshot().cook.is_some());
        },
    );
}

// Damaged frames rejected

/// Two successive frames of `key`'s probe from its recordings, and their characteristic.
fn successive_frames(key: &str) -> (Uuid, Frame, Frame) {
    let (file, name, at) = match key {
        "thermomix-sensor" => ("2026-12-16-tm7-cook.jsonl", "EstimatorCookStatus", 200),
        "thermopro-tp904" => ("2026-12-23-power-cycle.jsonl", "fff2", 1),
        _ => panic!("{key}: no recorded frames chosen here; a new probe needs two"),
    };
    let recorded = frames(key, file, name);
    (named_characteristic(key, name), recorded[at].clone(), recorded[at + 1].clone())
}

#[test]
fn corrupted_frame() {
    for driver in DRIVERS {
        let (uuid, valid, next) = successive_frames(driver.key());
        let mut session = driver.open_session();
        session.on_frame(uuid, &valid.value, valid.at()).unwrap();
        let before = *session.snapshot();
        let mut damaged = next.value.clone();
        damaged[3] ^= 0x10;
        assert!(session.on_frame(uuid, &damaged, next.at()).is_err(), "{}", driver.key());
        assert_eq!(*session.snapshot(), before, "{}", driver.key());
    }
}

// Silence threshold

/// The characteristic that a recording of `probe` calls `name`, from the probe's driver.
fn named_characteristic(probe: &str, name: &str) -> Uuid {
    DRIVERS
        .iter()
        .find(|driver| driver.key() == probe)
        .and_then(|driver| {
            driver.characteristic_names().iter().find(|(n, _)| *n == name).map(|(_, uuid)| *uuid)
        })
        .unwrap_or_else(|| panic!("{probe}: its driver names no characteristic {name}"))
}

/// When the probe's latest reading in `snapshot` was received, if it holds one.
fn latest_reading(snapshot: &Snapshot) -> Option<Timestamp> {
    snapshot
        .channels
        .iter()
        .filter(|channel| channel.measured_by_probe)
        .map(|channel| channel.received_at)
        .max()
}

#[test]
fn every_recorded_frame_file() {
    let mut gaps = 0;
    for driver in DRIVERS {
        let key = driver.key();
        let threshold = driver.silent_after_millis();
        for (_, file) in recordings_within_reach().into_iter().filter(|(probe, _)| probe == key) {
            let mut session = driver.open_session();
            let mut heard: Option<Timestamp> = None;
            for event in recording(key, &file) {
                let Event::Frame(frame) = event else { break };
                let uuid = named_characteristic(key, &frame.characteristic);
                // A damaged frame leaves the previous readings, so it brings no new one.
                let _ = session.on_frame(uuid, &frame.value, frame.at());
                let latest = latest_reading(session.snapshot());
                if latest > heard {
                    if let (Some(before), Some(now)) = (heard, latest) {
                        let gap = now.millis_since(before);
                        assert!(
                            gap < threshold,
                            "{key}/{file}: {gap} ms without new readings up to {} ms, the \
                             threshold is {threshold} ms",
                            now.millis()
                        );
                        gaps += 1;
                    }
                    heard = latest;
                }
            }
        }
    }
    assert!(gaps > 0, "no two new readings in the recordings within reach");
}

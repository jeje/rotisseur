//! The `probe-drivers` scenarios, across every driver.

#![expect(
    clippy::indexing_slicing,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_core::driver::{Driver, GattOperation, Session};
use rotisseur_core::thermomix_sensor::characteristic;
use rotisseur_core::{DRIVERS, claimant};
use rotisseur_testkit::{frames, with_advertisement};

// Discovery filter

#[test]
fn supported_probe_found() {
    with_advertisement("thermomix-sensor", "advertisement-charger.json", |advertisement| {
        assert_eq!(claimant(advertisement).map(|driver| driver.name()), Some("Thermomix Sensor"));
        let claiming = DRIVERS.iter().filter(|driver| driver.claims(advertisement));
        assert_eq!(claiming.map(Driver::name).collect::<Vec<_>>(), ["Thermomix Sensor"]);
    });
}

#[test]
fn unrelated_device_ignored() {
    with_advertisement("thermomix-sensor", "advertisement-unrelated.json", |advertisement| {
        assert!(claimant(advertisement).is_none());
        assert!(!DRIVERS.iter().any(|driver| driver.claims(advertisement)));
    });
}

// Read-only connection

#[test]
fn connection_script_audit() {
    for driver in DRIVERS {
        let script = driver.connection_script();
        assert_ne!(script.len(), 0, "{}", driver.name());
        for operation in script {
            assert!(
                matches!(operation, GattOperation::Read(_) | GattOperation::Subscribe(_)),
                "{}: {operation:?}",
                driver.name()
            );
        }
    }
}

// Session from the scan

#[test]
fn session_from_the_scan() {
    let statuses = frames("thermomix-sensor", "2026-12-16-tm7-cook.jsonl", "EstimatorCookStatus");
    let status = &statuses[200];
    with_advertisement("thermomix-sensor", "advertisement-charger.json", |advertisement| {
        let mut session = claimant(advertisement).unwrap().open_session();
        let uuid = characteristic::ESTIMATOR_COOK_STATUS;
        session.on_frame(uuid, &status.value, status.at()).unwrap();
        assert!(session.snapshot().cook.is_some());
    });
}

// Damaged frames rejected

#[test]
fn corrupted_frame() {
    let statuses = frames("thermomix-sensor", "2026-12-16-tm7-cook.jsonl", "EstimatorCookStatus");
    let (valid, next) = (&statuses[200], &statuses[201]);
    for driver in DRIVERS {
        let mut session = driver.open_session();
        let uuid = characteristic::ESTIMATOR_COOK_STATUS;
        session.on_frame(uuid, &valid.value, valid.at()).unwrap();
        let before = *session.snapshot();
        let mut damaged = next.value.clone();
        damaged[3] ^= 0x10;
        assert!(session.on_frame(uuid, &damaged, next.at()).is_err());
        assert_eq!(*session.snapshot(), before);
    }
}

//! The `core-bindings` scenarios: the bindings give what the core gives, on every fixture.

#![expect(
    clippy::indexing_slicing,
    clippy::panic,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use core::fmt::Debug;

use rotisseur_core::driver::{self, Driver, Session, Uuid};
use rotisseur_core::{AnyDriver, DRIVERS, model, thermopro_tp904};
use rotisseur_testkit::{
    Event, Scan, advertisement_fixtures, at_seconds, frames, recording, recording_fixtures,
    with_advertisement,
};
use rotisseur_uniffi::{
    Advertisement, BindingError, Channel, CharacteristicId, CookStatus, DiscoveryCondition,
    DiscoveryFilter, FrameError, GattOperation, ProbeSession, Snapshot, claimant, drivers,
};

// Drivers as data. The comparisons below read both sides without the bindings' conversions, so
// that a conversion that swaps or drops a value fails them.

fn same_condition(core: &driver::DiscoveryCondition, bound: &DiscoveryCondition) -> bool {
    match (core, bound) {
        (driver::DiscoveryCondition::LocalName(core), DiscoveryCondition::LocalName { name }) => {
            core == name
        }
        (driver::DiscoveryCondition::Service(core), DiscoveryCondition::Service { uuid }) => {
            core == uuid
        }
        _ => false,
    }
}

fn same_filter(core: &driver::DiscoveryFilter, bound: &DiscoveryFilter) -> bool {
    core.rules.len() == bound.rules.len()
        && core.rules.iter().zip(&bound.rules).all(|(core, bound)| {
            core.conditions.len() == bound.conditions.len()
                && core.conditions.iter().zip(&bound.conditions).all(|(c, b)| same_condition(c, b))
        })
}

fn same_characteristic(core: driver::CharacteristicId, bound: CharacteristicId) -> bool {
    core.service == bound.service && core.characteristic == bound.characteristic
}

fn same_operation(core: &driver::GattOperation, bound: &GattOperation) -> bool {
    match (core, bound) {
        (driver::GattOperation::Read(core), GattOperation::Read { characteristic })
        | (driver::GattOperation::Subscribe(core), GattOperation::Subscribe { characteristic }) => {
            same_characteristic(*core, *characteristic)
        }
        (
            driver::GattOperation::Write(core, bytes),
            GattOperation::Write { characteristic, value },
        ) => same_characteristic(*core, *characteristic) && *bytes == value.as_slice(),
        _ => false,
    }
}

#[test]
fn same_drivers_as_the_core() {
    let bound = drivers();
    assert_eq!(bound.len(), DRIVERS.len());
    for (core, bound) in DRIVERS.iter().zip(&bound) {
        let key = core.key();
        assert_eq!(bound.key, key);
        assert_eq!(bound.name, core.name(), "{key}");
        // Capabilities are compared by name: both enums name their variants alike.
        let capabilities: Vec<String> =
            core.capabilities().iter().map(|capability| format!("{capability:?}")).collect();
        let bound_capabilities: Vec<String> =
            bound.capabilities.iter().map(|capability| format!("{capability:?}")).collect();
        assert_eq!(bound_capabilities, capabilities, "{key}");
        assert!(
            same_filter(&core.discovery_filter(), &bound.discovery_filter),
            "{key}: {:?}",
            bound.discovery_filter
        );
        let script = core.connection_script();
        assert!(
            script.len() == bound.connection_script.len()
                && script.iter().zip(&bound.connection_script).all(|(c, b)| same_operation(c, b)),
            "{key}: {:?}",
            bound.connection_script
        );
    }
}

// Same scan rule

#[test]
fn every_recorded_advertisement() {
    let mut claimed = 0;
    let mut unclaimed = 0;
    for (probe, file) in &advertisement_fixtures() {
        for scan in Scan::ALL {
            with_advertisement(probe, file, scan, |advertisement| {
                let expected =
                    rotisseur_core::claimant(advertisement).map(|driver| driver.key().to_owned());
                let bound = claimant(Advertisement::from(advertisement));
                assert_eq!(bound, expected, "{probe}/{file}, {scan:?} scan");
                if bound.is_some() {
                    claimed += 1;
                } else {
                    unclaimed += 1;
                }
            });
        }
    }
    assert!(
        claimed > 0 && unclaimed > 0,
        "the fixtures hold {claimed} claimed and {unclaimed} unclaimed advertisements: this \
         scenario needs both"
    );
}

// Operations a client can be asked to perform

/// Whether a client can carry `operation` out without bonding and without choosing what to write.
/// The match names every operation the bindings can express, without a wildcard: one added to
/// `GattOperation` fails to compile here until this scenario decides.
const fn carried_out_as_given(operation: &GattOperation) -> bool {
    match operation {
        GattOperation::Read { .. } | GattOperation::Subscribe { .. } => true,
        GattOperation::Write { value, .. } => !value.is_empty(),
    }
}

#[test]
fn operations_a_client_can_be_asked_to_perform() {
    for driver in drivers() {
        assert!(!driver.connection_script.is_empty(), "{}: no connection script", driver.key);
        assert!(
            driver.connection_script.iter().all(carried_out_as_given),
            "{}: {:?}",
            driver.key,
            driver.connection_script
        );
    }
}

// Sessions. The comparisons below read the core's values without the bindings' conversions too.

const SENSOR: &str = "thermomix-sensor";
const COOK: &str = "2026-12-16-tm7-cook.jsonl";

/// Whether a value of the core and its mirror print alike: both name their variants and fields
/// alike, so an enum or an error mapped to the wrong variant prints otherwise.
fn same_name(core: &impl Debug, bound: &impl Debug) -> bool {
    format!("{core:?}") == format!("{bound:?}")
}

/// The characteristic that a recording of `probe` calls `name`, from the probe's driver, as the
/// core's tests find it.
fn characteristic(probe: &str, name: &str) -> Uuid {
    core_driver(probe).characteristic_names().iter().find(|(n, _)| *n == name).map_or_else(
        || panic!("{probe}: its driver names no characteristic {name}"),
        |(_, uuid)| *uuid,
    )
}

/// The core's driver of the probe whose folder is `probe`: a driver's key names its folder.
fn core_driver(probe: &str) -> &'static AnyDriver {
    DRIVERS
        .iter()
        .find(|driver| driver.key() == probe)
        .unwrap_or_else(|| panic!("{probe}: a recording of a probe without a driver"))
}

fn same_channel(core: &model::Channel, bound: &Channel) -> bool {
    let model::Channel { kind, celsius, measured_by_probe, received_at } = *core;
    same_name(&kind, &bound.kind)
        && celsius.to_bits() == bound.celsius.to_bits()
        && measured_by_probe == bound.measured_by_probe
        && received_at.millis() == bound.received_at_millis
}

fn same_cook(core: Option<&model::CookStatus>, bound: Option<&CookStatus>) -> bool {
    match (core, bound) {
        (None, None) => true,
        (Some(core), Some(bound)) => {
            let model::CookStatus {
                state,
                target_celsius,
                remaining_seconds,
                elapsed_cooking_seconds,
            } = *core;
            same_name(&state, &bound.state)
                && target_celsius.map(f32::to_bits) == bound.target_celsius.map(f32::to_bits)
                && remaining_seconds == bound.remaining_seconds
                && elapsed_cooking_seconds == bound.elapsed_cooking_seconds
        }
        _ => false,
    }
}

fn same_snapshot(core: &model::Snapshot, bound: &Snapshot) -> bool {
    let model::Snapshot { channels, cook, battery_percent, signal_dbm, docked, login_refused } =
        core;
    let channels: Vec<model::Channel> = channels.iter().collect();
    channels.len() == bound.channels.len()
        && channels.iter().zip(&bound.channels).all(|(c, b)| same_channel(c, b))
        && same_cook(cook.as_ref(), bound.cook.as_ref())
        && *battery_percent == bound.battery_percent
        && *signal_dbm == bound.signal_dbm
        && *docked == bound.docked
        && *login_refused == bound.login_refused
}

/// What a session of the core and a session through the bindings said of one recorded event.
enum Step {
    Frame(Result<(), driver::FrameError>, Result<(), FrameError>),
    Disconnected(driver::Disconnection, rotisseur_uniffi::Disconnection),
}

/// Feeds the recording `file` of `probe`, at its recorded times, to a session of the core and to
/// one through the bindings; checks after each event that both hold the same snapshot, and hands
/// `check` what both said, with the event's line in the file.
fn replay(probe: &str, file: &str, mut check: impl FnMut(&str, Step)) {
    let mut core = core_driver(probe).open_session();
    let bound = ProbeSession::new(probe.to_owned()).unwrap();
    for (index, event) in recording(probe, file).into_iter().enumerate() {
        let line = format!("{probe}/{file}:{}", index + 1);
        let step = match event {
            Event::Frame(frame) => {
                let uuid = characteristic(probe, &frame.characteristic);
                let at = frame.at();
                let core = core.on_frame(uuid, &frame.value, at);
                Step::Frame(core, bound.on_frame(uuid, frame.value, at.millis()))
            }
            Event::Disconnected { t } => {
                let at = at_seconds(t);
                Step::Disconnected(core.on_disconnected(at), bound.on_disconnected(at.millis()))
            }
        };
        let snapshot = bound.snapshot();
        assert!(same_snapshot(core.snapshot(), &snapshot), "{line}: {snapshot:?}");
        check(&line, step);
    }
}

// Session from the scan

#[test]
fn session_from_the_scan() {
    let statuses = frames(SENSOR, COOK, "EstimatorCookStatus");
    let status = &statuses[200];
    with_advertisement(SENSOR, "advertisement-charger.json", Scan::Passive, |advertisement| {
        let key = claimant(Advertisement::from(advertisement)).unwrap();
        let session = ProbeSession::new(key).unwrap();
        let uuid = characteristic(SENSOR, "EstimatorCookStatus");
        session.on_frame(uuid, status.value.clone(), status.at().millis()).unwrap();
        assert!(session.snapshot().cook.is_some());
    });
}

// Unknown driver key

#[test]
fn unknown_driver_key() {
    let key = "no-such-probe";
    assert!(drivers().iter().all(|driver| driver.key != key));
    let error = ProbeSession::new(key.to_owned()).unwrap_err();
    assert_eq!(error, BindingError::UnknownDriver { key: key.to_owned() });
}

// Every recorded frame

#[test]
fn every_recorded_frame() {
    let mut frames = 0;
    for (probe, file) in &recording_fixtures() {
        replay(probe, file, |line, step| {
            if let Step::Frame(core, bound) = step {
                assert!(same_name(&core, &bound), "{line}: {bound:?}, the core says {core:?}");
                frames += 1;
            }
        });
    }
    assert!(frames > 0, "no recorded frame under the probe fixtures");
}

// Damaged frame

#[test]
fn damaged_frame() {
    let statuses = frames(SENSOR, COOK, "EstimatorCookStatus");
    let (valid, next) = (&statuses[200], &statuses[201]);
    let uuid = characteristic(SENSOR, "EstimatorCookStatus");
    let mut altered = next.value.clone();
    altered[3] ^= 0x10;
    // A frame cut short too, so that the reason that carries values crosses as well.
    let cut = next.value[..next.value.len() - 1].to_vec();
    let mut reasons = Vec::new();
    for damaged in [altered, cut] {
        let mut core = core_driver(SENSOR).open_session();
        let session = ProbeSession::new(SENSOR.to_owned()).unwrap();
        core.on_frame(uuid, &valid.value, valid.at()).unwrap();
        session.on_frame(uuid, valid.value.clone(), valid.at().millis()).unwrap();
        let before = session.snapshot();
        let reason = core.on_frame(uuid, &damaged, next.at()).unwrap_err();
        let error = session.on_frame(uuid, damaged, next.at().millis()).unwrap_err();
        assert!(same_name(&reason, &error), "{error:?}, the core says {reason:?}");
        assert_eq!(error.to_string(), reason.to_string());
        assert_eq!(session.snapshot(), before);
        reasons.push(error);
    }
    assert!(
        matches!(reasons[..], [FrameError::BadChecksum, FrameError::WrongLength { .. }]),
        "{reasons:?}"
    );
}

// Replay at recorded times

/// The time given with each event of the recording `file` of `probe`, and the snapshot after it,
/// through a new session of the bindings.
fn replay_through_bindings(probe: &str, file: &str) -> Vec<(u64, Snapshot)> {
    let session = ProbeSession::new(probe.to_owned()).unwrap();
    recording(probe, file)
        .into_iter()
        .map(|event| {
            let at_millis = match event {
                Event::Frame(frame) => {
                    let at_millis = frame.at().millis();
                    let uuid = characteristic(probe, &frame.characteristic);
                    // A damaged frame leaves the previous values, which the replays compare.
                    let _ = session.on_frame(uuid, frame.value, at_millis);
                    at_millis
                }
                Event::Disconnected { t } => {
                    let at_millis = at_seconds(t).millis();
                    session.on_disconnected(at_millis);
                    at_millis
                }
            };
            (at_millis, session.snapshot())
        })
        .collect()
}

#[test]
fn replay_at_recorded_times() {
    let mut readings = 0;
    for (probe, file) in &recording_fixtures() {
        let first = replay_through_bindings(probe, file);
        assert!(first == replay_through_bindings(probe, file), "{probe}/{file}: replays differ");
        // A reading that an event brings carries the time given with that event.
        let mut before: Vec<Channel> = Vec::new();
        for (at_millis, snapshot) in &first {
            for channel in snapshot.channels.iter().filter(|channel| !before.contains(channel)) {
                assert_eq!(channel.received_at_millis, *at_millis, "{probe}/{file}: {channel:?}");
                readings += 1;
            }
            before.clone_from(&snapshot.channels);
        }
    }
    assert!(readings > 0, "no reading in the recordings under the probe fixtures");
}

// Every recorded disconnection

#[test]
fn every_recorded_disconnection() {
    let mut disconnections = 0;
    for (probe, file) in &recording_fixtures() {
        replay(probe, file, |line, step| {
            if let Step::Disconnected(core, bound) = step {
                assert!(same_name(&core, &bound), "{line}: {bound:?}, the core says {core:?}");
                disconnections += 1;
            }
        });
    }
    assert!(disconnections > 0, "no recorded disconnection under the probe fixtures");
}

// Refused login

/// The answer `probes/thermopro-tp904/README.md` documents for a refused login. No fixture holds
/// it: it was recorded for a login of nine zero bytes, which no driver writes.
const REFUSED_LOGIN: [u8; 5] = [0x01, 0x02, 0x0F, 0x26, 0x38];

#[test]
fn refused_login() {
    let probe = thermopro_tp904::ThermoproTp904.key();
    let reply = thermopro_tp904::characteristic::REPLY;
    let at = at_seconds(1.0);
    let mut core = core_driver(probe).open_session();
    let bound = ProbeSession::new(probe.to_owned()).unwrap();
    core.on_frame(reply, &REFUSED_LOGIN, at).unwrap();
    bound.on_frame(reply, REFUSED_LOGIN.to_vec(), at.millis()).unwrap();
    assert!(bound.snapshot().login_refused);
    assert!(same_snapshot(core.snapshot(), &bound.snapshot()));
    let (core, bound) = (core.on_disconnected(at), bound.on_disconnected(at.millis()));
    assert_eq!(core, driver::Disconnection::LoginRefused);
    assert_eq!(bound, rotisseur_uniffi::Disconnection::LoginRefused);
}

// The probe listing

/// A made-up address ending in `last`, from the range RFC 7042 reserves for documentation.
fn made_up_address(last: u8) -> String {
    format!("00:00:5E:00:53:{last:02X}")
}

#[test]
fn same_listing_as_the_core() {
    for address in [made_up_address(0xAB), made_up_address(0xAB).to_lowercase(), made_up_address(1)]
    {
        let core = rotisseur_core::listing::address_key(&address).to_string();
        assert_eq!(rotisseur_uniffi::address_key(&address), core, "{address}");
    }

    let registered = DRIVERS[0].key();
    for keys in [vec![registered, registered], vec![registered, "retired-probe", registered]] {
        let core: Vec<String> =
            rotisseur_core::listing::probe_labels(&keys).map(|label| label.to_string()).collect();
        let owned: Vec<String> = keys.iter().map(ToString::to_string).collect();
        assert_eq!(rotisseur_uniffi::probe_labels(&owned), core, "{keys:?}");
    }

    let name = DRIVERS[0].name();
    for (key, label) in [
        (registered, name.to_owned()),
        (registered, format!("{name} (2)")),
        ("retired-probe", "retired-probe (2)".to_owned()),
    ] {
        let core = rotisseur_core::listing::short_label(key, &label).to_string();
        assert_eq!(rotisseur_uniffi::short_label(key, &label), core, "{label}");
    }

    for signal_dbm in [-70, -71, -85, -86] {
        let core = rotisseur_core::listing::scan_signal_level(signal_dbm);
        let bound = rotisseur_uniffi::scan_signal_level(signal_dbm);
        assert!(same_name(&core, &bound), "{signal_dbm} dBm: {bound:?}, the core says {core:?}");
    }

    for reported_dbm in [-128, -127, -60, 126, 127] {
        let core = rotisseur_core::signal::measured_rssi(reported_dbm);
        assert_eq!(rotisseur_uniffi::measured_rssi(reported_dbm), core, "{reported_dbm} dBm");
    }

    let now = 1_800_000_000_000;
    let window = rotisseur_core::listing::NEARBY_WITHIN_MILLIS;
    for last_seen in [None, Some(now), Some(now - window + 1), Some(now - window), Some(now + 1)] {
        let core = rotisseur_core::listing::presence(last_seen, now);
        let bound = rotisseur_uniffi::presence(last_seen, now);
        assert!(same_name(&core, &bound), "{last_seen:?}: {bound:?}, the core says {core:?}");
    }
}

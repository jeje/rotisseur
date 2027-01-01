//! The `probe-listing` scenarios: address key, probe labels, short labels, scan signal level and
//! presence.

use rotisseur_core::DRIVERS;
use rotisseur_core::driver::Driver;
use rotisseur_core::listing::{
    Presence, ScanSignalLevel, address_key, presence, probe_labels, scan_signal_level, short_label,
};

/// A key that no registered driver has, as a saved probe keeps it once its driver is removed.
const RETIRED: &str = "retired-probe";

/// The time each scenario names T, in milliseconds since the Unix epoch.
const T: u64 = 1_800_000_000_000;

/// A made-up address ending in `last`, from the range RFC 7042 reserves for documentation.
fn made_up_address(last: u8) -> String {
    format!("00:00:5E:00:53:{last:02X}")
}

/// The probe labels of `keys`, as a client shows them.
fn labels(keys: &[&str]) -> Vec<String> {
    probe_labels(keys).map(|label| label.to_string()).collect()
}

/// A registered driver's key and display name.
fn registered() -> (&'static str, &'static str) {
    let driver = DRIVERS[0];
    (driver.key(), driver.name())
}

#[test]
fn two_probes_of_one_type() {
    let (key, name) = registered();

    assert_eq!(labels(&[key, RETIRED, key]), [name, RETIRED, &format!("{name} (2)")]);
}

#[test]
fn nearby_probe_after_the_saved_ones() {
    let (key, name) = registered();
    let saved = [key];
    let nearby = [key];

    let listed = labels(&[saved, nearby].concat());

    assert_eq!(listed.last().map(String::as_str), Some(format!("{name} (2)").as_str()));
}

#[test]
fn retired_driver() {
    assert_eq!(labels(&[RETIRED, RETIRED]), [RETIRED, "retired-probe (2)"]);
}

// Short labels

/// The short label of the label `label` of a probe of the driver `key`, as a client shows it.
fn short(key: &str, label: &str) -> String {
    short_label(key, label).to_string()
}

#[test]
fn second_probe_of_a_type() {
    let driver = DRIVERS[0];
    let name = driver.name();

    assert_eq!(short(driver.key(), &format!("{name} (2)")), format!("{} (2)", driver.short_name()));
    assert_eq!(short(driver.key(), name), driver.short_name());
}

#[test]
fn label_without_the_drivers_name() {
    let (key, name) = registered();
    let renamed = format!("{name}s (2)");

    assert_eq!(short(key, &renamed), renamed);
    assert_eq!(short(RETIRED, "retired-probe (2)"), "retired-probe (2)");
}

// Address key, scan signal level and presence

#[test]
fn same_address_in_another_case() {
    let address = made_up_address(0xAB);
    let lowercase = address.to_lowercase();

    assert_eq!(address_key(&address), address_key(&lowercase));
    assert_eq!(address_key(&lowercase).to_string(), address);
}

#[test]
fn different_addresses() {
    let (one, other) = (made_up_address(0xAB), made_up_address(0xAC));

    assert_ne!(address_key(&one), address_key(&other));
}

#[test]
fn either_side_of_each_threshold() {
    let levels = [-70, -71, -85, -86].map(scan_signal_level);

    assert_eq!(
        levels,
        [
            ScanSignalLevel::Good,
            ScanSignalLevel::Fair,
            ScanSignalLevel::Fair,
            ScanSignalLevel::Weak
        ]
    );
}

#[test]
fn heard_within_the_window() {
    assert_eq!(presence(Some(T), T), Presence::Nearby);
    assert_eq!(presence(Some(T), T + 29_999), Presence::Nearby);
}

#[test]
fn window_elapsed() {
    assert_eq!(presence(Some(T), T + 30_000), Presence::Away { last_seen_unix_millis: T });
}

#[test]
fn never_heard() {
    assert_eq!(presence(None, T), Presence::Unseen);
}

#[test]
fn clock_set_back() {
    assert_eq!(presence(Some(T), T - 1), Presence::Away { last_seen_unix_millis: T });
}

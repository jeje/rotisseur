//! A signal strength as controllers report it: one test per rule of the `signal` module.

use rotisseur_domain::signal::measured_rssi;

#[test]
fn the_controllers_range_is_measured() {
    assert_eq!(measured_rssi(-127), Some(-127));
    assert_eq!(measured_rssi(-60), Some(-60));
    assert_eq!(measured_rssi(0), Some(0));
    assert_eq!(measured_rssi(126), Some(126));
}

#[test]
fn not_available_is_no_measure() {
    assert_eq!(measured_rssi(127), None);
}

#[test]
fn a_value_outside_the_range_is_no_measure() {
    for reported in [i32::MIN, -128, 128, 255, i32::MAX] {
        assert_eq!(measured_rssi(reported), None, "{reported}");
    }
}

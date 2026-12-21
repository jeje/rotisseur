//! Advertisement fixtures: what a passive and an active scan receive of them, and the fixtures
//! the test kit refuses.

use rotisseur_domain::driver::{ManufacturerData, Uuid, uuid};
use rotisseur_testkit::{AdvertisementFixture, Scan};

/// A probe that sends its service and manufacturer data in the advertising packet, and its name in
/// the scan response.
const SPLIT: &str = r#"{
    "advertising": {
        "service_uuids": ["0000180f-0000-1000-8000-00805f9b34fb"],
        "manufacturer_data": { "0xFFFF": "0102" }
    },
    "scan_response": {
        "name": "Probe",
        "service_uuids": ["0000181a-0000-1000-8000-00805f9b34fb"]
    },
    "note": "Synthetic."
}"#;

#[test]
fn passive_scan_receives_the_advertising_packet_alone() {
    AdvertisementFixture::parse("split", SPLIT).with(Scan::Passive, |advertisement| {
        assert_eq!(advertisement.local_name, None);
        assert_eq!(advertisement.service_uuids, [uuid!("0000180f-0000-1000-8000-00805f9b34fb")]);
        assert_eq!(
            advertisement.manufacturer_data,
            [ManufacturerData { company_id: 0xFFFF, data: &[0x01, 0x02] }]
        );
    });
}

#[test]
fn active_scan_merges_both_packets() {
    AdvertisementFixture::parse("split", SPLIT).with(Scan::Active, |advertisement| {
        assert_eq!(advertisement.local_name, Some("Probe"));
        assert_eq!(
            advertisement.service_uuids,
            [
                uuid!("0000180f-0000-1000-8000-00805f9b34fb"),
                uuid!("0000181a-0000-1000-8000-00805f9b34fb"),
            ]
        );
        assert_eq!(
            advertisement.manufacturer_data,
            [ManufacturerData { company_id: 0xFFFF, data: &[0x01, 0x02] }]
        );
    });
}

#[test]
fn active_scan_without_a_scan_response() {
    let fixture = AdvertisementFixture::parse("alone", r#"{"advertising": {"name": "Probe"}}"#);
    fixture.with(Scan::Active, |advertisement| {
        assert_eq!(advertisement.local_name, Some("Probe"));
        assert_eq!(advertisement.service_uuids, [] as [Uuid; 0]);
    });
}

#[test]
#[should_panic(expected = "unknown field `colour`")]
fn unknown_field_in_a_packet_rejected() {
    let _ = AdvertisementFixture::parse("typo", r#"{"advertising": {"colour": "red"}}"#);
}

#[test]
#[should_panic(expected = "unknown field `name`")]
fn packet_fields_outside_a_packet_rejected() {
    let _ = AdvertisementFixture::parse("flat", r#"{"advertising": {}, "name": "Probe"}"#);
}

#[test]
#[should_panic(expected = "missing field `advertising`")]
fn advertising_packet_required() {
    let _ = AdvertisementFixture::parse("empty", r#"{"scan_response": {"name": "Probe"}}"#);
}

#[test]
#[should_panic(expected = "a name in both packets")]
fn name_in_both_packets_rejected() {
    let _ = AdvertisementFixture::parse(
        "twice",
        r#"{"advertising": {"name": "Pro"}, "scan_response": {"name": "Probe"}}"#,
    );
}

#[test]
#[should_panic(expected = "manufacturer data of one company in both packets")]
fn company_in_both_packets_rejected() {
    let _ = AdvertisementFixture::parse(
        "twice",
        r#"{"advertising": {"manufacturer_data": {"0xFFFF": "01"}},
            "scan_response": {"manufacturer_data": {"0xFFFF": "02"}}}"#,
    );
}

#[test]
#[should_panic(expected = "company identifier 0xffff")]
fn lowercase_company_identifier_rejected() {
    let _ = AdvertisementFixture::parse(
        "case",
        r#"{"advertising": {"manufacturer_data": {"0xffff": "01"}}}"#,
    );
}

#[test]
#[should_panic(expected = "company identifier 0x86E")]
fn short_company_identifier_rejected() {
    let _ = AdvertisementFixture::parse(
        "short",
        r#"{"advertising": {"manufacturer_data": {"0x86E": "01"}}}"#,
    );
}

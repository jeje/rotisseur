//! An advertising packet as raw AD structures, decoded into an advertisement: against every
//! advertisement fixture, then one test per decoding rule on hand-written bytes.

use rotisseur_domain::driver::{
    Advertisement, AdvertisingPacket, MAX_MANUFACTURER_DATA, MAX_SERVICE_UUIDS, ManufacturerData,
    uuid,
};
use rotisseur_testkit::{AdvertisementFixture, Scan, advertisement_fixtures, fixtures_dir};

/// The advertising packet of every fixture, encoded as a controller receives it, decodes to what
/// a passive scan receives.
#[test]
fn every_fixture_decodes_to_what_a_passive_scan_receives() {
    let fixtures = advertisement_fixtures();
    assert_ne!(fixtures, []);
    for (probe, file) in &fixtures {
        let fixture = AdvertisementFixture::read(probe, file);
        let bytes = fixture.advertising_bytes();
        let packet = AdvertisingPacket::parse(&bytes);
        fixture.with(Scan::Passive, |expected| {
            assert_eq!(
                packet.advertisement(),
                *expected,
                "{}",
                fixtures_dir(probe).join(file).display()
            );
        });
    }
}

#[test]
fn uuids_of_every_width_are_widened_with_the_base_uuid() {
    let bytes = [
        3, 0x02, 0x0F, 0x18, // incomplete 16-bit list: 180f
        5, 0x05, 0x78, 0x56, 0x34, 0x12, // complete 32-bit list: 12345678
        17, 0x07, 0x20, 0x61, 0x5d, 0xf1, 0x88, 0x0c, 0xa4, 0x96, 0x13, 0x47, 0x04, 0x0c, 0x40,
        0x52, 0x14, 0x89, // complete 128-bit list, little-endian
    ];
    let packet = AdvertisingPacket::parse(&bytes);
    assert_eq!(
        packet.advertisement().service_uuids,
        [
            uuid!("0000180f-0000-1000-8000-00805f9b34fb"),
            uuid!("12345678-0000-1000-8000-00805f9b34fb"),
            uuid!("89145240-0c04-4713-96a4-0c88f15d6120"),
        ]
    );
}

#[test]
fn the_complete_name_wins_over_the_shortened_one() {
    let bytes = [3, 0x08, b'T', b'M', 4, 0x09, b'T', b'M', b'7'];
    assert_eq!(AdvertisingPacket::parse(&bytes).advertisement().local_name, Some("TM7"));
    let shortened = [3, 0x08, b'T', b'M'];
    assert_eq!(AdvertisingPacket::parse(&shortened).advertisement().local_name, Some("TM"));
}

#[test]
fn a_name_that_is_not_utf8_is_ignored() {
    let bytes = [3, 0x09, 0xFF, 0xFE];
    assert_eq!(AdvertisingPacket::parse(&bytes).advertisement().local_name, None);
}

#[test]
fn manufacturer_data_takes_its_company_identifier_little_endian() {
    let bytes = [5, 0xFF, 0x6E, 0x08, 0x00, 0x01, 3, 0xFF, 0xFF, 0xFF];
    assert_eq!(
        AdvertisingPacket::parse(&bytes).advertisement().manufacturer_data,
        [
            ManufacturerData { company_id: 0x086E, data: &[0x00, 0x01] },
            ManufacturerData { company_id: 0xFFFF, data: &[] },
        ]
    );
}

#[test]
fn manufacturer_data_without_a_company_identifier_is_ignored() {
    let bytes = [2, 0xFF, 0x6E];
    assert_eq!(AdvertisingPacket::parse(&bytes).advertisement().manufacturer_data, []);
}

#[test]
fn decoding_stops_at_the_padding() {
    let bytes = [3, 0x03, 0x0F, 0x18, 0, 3, 0x09, b'N', b'o', 0, 0];
    let packet = AdvertisingPacket::parse(&bytes);
    assert_eq!(packet.advertisement().service_uuids.len(), 1);
    assert_eq!(packet.advertisement().local_name, None);
}

#[test]
fn a_structure_longer_than_the_packet_ends_it() {
    let bytes = [3, 0x09, b'O', b'K', 9, 0x09, b'c', b'u', b't'];
    assert_eq!(AdvertisingPacket::parse(&bytes).advertisement().local_name, Some("OK"));
}

#[test]
fn bytes_that_make_no_whole_uuid_are_ignored() {
    let bytes = [4, 0x03, 0x0F, 0x18, 0x0A];
    assert_eq!(AdvertisingPacket::parse(&bytes).advertisement().service_uuids.len(), 1);
}

#[test]
fn entries_beyond_the_limits_are_ignored() {
    let mut bytes = Vec::new();
    for _ in 0..=MAX_SERVICE_UUIDS {
        bytes.extend_from_slice(&[3, 0x03, 0x0F, 0x18]);
    }
    for _ in 0..=MAX_MANUFACTURER_DATA {
        bytes.extend_from_slice(&[3, 0xFF, 0xFF, 0xFF]);
    }
    let packet = AdvertisingPacket::parse(&bytes);
    assert_eq!(packet.advertisement().service_uuids.len(), MAX_SERVICE_UUIDS);
    assert_eq!(packet.advertisement().manufacturer_data.len(), MAX_MANUFACTURER_DATA);
}

#[test]
fn an_empty_packet_advertises_nothing() {
    let packet = AdvertisingPacket::parse(&[]);
    assert_eq!(packet.advertisement(), Advertisement::default());
}

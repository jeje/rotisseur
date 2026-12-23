//! Discovery: what a scan saw of a device, and the filter a driver recognises its probe with.

use super::Uuid;

/// Manufacturer-specific data of an advertisement.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ManufacturerData<'a> {
    /// Company identifier assigned by the Bluetooth SIG.
    pub company_id: u16,
    /// The bytes after the company identifier.
    pub data: &'a [u8],
}

/// What a scan saw of one device: its advertising packet alone from a passive scan, or merged with
/// its scan response from an active one.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub struct Advertisement<'a> {
    /// Advertised local name.
    pub local_name: Option<&'a str>,
    /// Advertised service UUIDs, each in its 128-bit form: a client widens a 16- or 32-bit UUID
    /// with the Bluetooth base UUID, `0000xxxx-0000-1000-8000-00805f9b34fb`, before passing it.
    pub service_uuids: &'a [Uuid],
    /// Manufacturer-specific data.
    pub manufacturer_data: &'a [ManufacturerData<'a>],
}

// The discovery filter is written by hand: Bluetooth crates either parse raw advertising data or
// wrap a platform scanner and need `std`. None evaluates a declarative filter without `std`.

/// The most service UUIDs an [`AdvertisingPacket`] keeps: a legacy packet's 31 bytes hold 14
/// 16-bit ones at most. Further ones are ignored.
pub const MAX_SERVICE_UUIDS: usize = 16;

/// The most manufacturer data entries an [`AdvertisingPacket`] keeps. Further ones are ignored.
pub const MAX_MANUFACTURER_DATA: usize = 8;

/// The Bluetooth base UUID, `00000000-0000-1000-8000-00805f9b34fb`, that a 16- or 32-bit UUID
/// widens to 128 bits in its first 32 bits.
const BASE_UUID: u128 = 0x0000_0000_0000_1000_8000_0080_5f9b_34fb;

// AD types, from the Bluetooth SIG's Assigned Numbers, section 2.3.
const INCOMPLETE_16_BIT_UUIDS: u8 = 0x02;
const COMPLETE_16_BIT_UUIDS: u8 = 0x03;
const INCOMPLETE_32_BIT_UUIDS: u8 = 0x04;
const COMPLETE_32_BIT_UUIDS: u8 = 0x05;
const INCOMPLETE_128_BIT_UUIDS: u8 = 0x06;
const COMPLETE_128_BIT_UUIDS: u8 = 0x07;
const SHORTENED_LOCAL_NAME: u8 = 0x08;
const COMPLETE_LOCAL_NAME: u8 = 0x09;
const MANUFACTURER_SPECIFIC_DATA: u8 = 0xFF;

// Written by hand: the one `no_std` crate that decodes AD structures, `trouble-host`, is a whole
// Bluetooth host stack, and this needs one loop over length-type-value records.

/// One advertising packet as a board's Bluetooth stack receives it: its AD structures, decoded
/// without a heap into what [`Advertisement`] holds. A board without a parsed advertisement, such
/// as an ESPHome gateway, hands the core the raw bytes.
#[derive(Debug, Clone, Copy)]
pub struct AdvertisingPacket<'a> {
    complete_name: Option<&'a str>,
    shortened_name: Option<&'a str>,
    service_uuids: [Uuid; MAX_SERVICE_UUIDS],
    service_count: usize,
    manufacturer_data: [ManufacturerData<'a>; MAX_MANUFACTURER_DATA],
    manufacturer_count: usize,
}

impl<'a> AdvertisingPacket<'a> {
    /// Decodes the AD structures of `bytes`, each a length byte, then a type byte and its data.
    /// Decoding stops at a zero length, the padding after the last structure, or at a structure
    /// longer than the bytes left. A name that is not UTF-8 is ignored, and so are the bytes of a
    /// UUID list that do not make a whole UUID.
    #[must_use]
    pub fn parse(bytes: &'a [u8]) -> Self {
        let mut packet = Self {
            complete_name: None,
            shortened_name: None,
            service_uuids: [Uuid::nil(); MAX_SERVICE_UUIDS],
            service_count: 0,
            manufacturer_data: [ManufacturerData { company_id: 0, data: &[] };
                MAX_MANUFACTURER_DATA],
            manufacturer_count: 0,
        };
        let mut rest = bytes;
        while let Some((&length, after)) = rest.split_first() {
            let Some((structure, next)) = after.split_at_checked(usize::from(length)) else {
                break;
            };
            let Some((&kind, data)) = structure.split_first() else {
                break;
            };
            packet.take(kind, data);
            rest = next;
        }
        packet
    }

    /// The advertisement this packet makes on its own: the complete local name, or else the
    /// shortened one, and every service and manufacturer data entry kept.
    #[must_use]
    pub fn advertisement(&self) -> Advertisement<'_> {
        Advertisement {
            local_name: self.complete_name.or(self.shortened_name),
            service_uuids: self.service_uuids.get(..self.service_count).unwrap_or_default(),
            manufacturer_data: self
                .manufacturer_data
                .get(..self.manufacturer_count)
                .unwrap_or_default(),
        }
    }

    fn take(&mut self, kind: u8, data: &'a [u8]) {
        match kind {
            INCOMPLETE_16_BIT_UUIDS | COMPLETE_16_BIT_UUIDS => {
                for &chunk in data.as_chunks::<2>().0 {
                    self.push_uuid(BASE_UUID | u128::from(u16::from_le_bytes(chunk)) << 96);
                }
            }
            INCOMPLETE_32_BIT_UUIDS | COMPLETE_32_BIT_UUIDS => {
                for &chunk in data.as_chunks::<4>().0 {
                    self.push_uuid(BASE_UUID | u128::from(u32::from_le_bytes(chunk)) << 96);
                }
            }
            INCOMPLETE_128_BIT_UUIDS | COMPLETE_128_BIT_UUIDS => {
                for &chunk in data.as_chunks::<16>().0 {
                    self.push_uuid(u128::from_le_bytes(chunk));
                }
            }
            COMPLETE_LOCAL_NAME => self.complete_name = core::str::from_utf8(data).ok(),
            SHORTENED_LOCAL_NAME => self.shortened_name = core::str::from_utf8(data).ok(),
            MANUFACTURER_SPECIFIC_DATA => {
                if let (Some((&company_id, rest)), Some(slot)) = (
                    data.split_first_chunk::<2>(),
                    self.manufacturer_data.get_mut(self.manufacturer_count),
                ) {
                    *slot =
                        ManufacturerData { company_id: u16::from_le_bytes(company_id), data: rest };
                    self.manufacturer_count += 1;
                }
            }
            _ => {}
        }
    }

    fn push_uuid(&mut self, bits: u128) {
        if let Some(slot) = self.service_uuids.get_mut(self.service_count) {
            *slot = Uuid::from_u128(bits);
            self.service_count += 1;
        }
    }
}

/// One condition of a [`DiscoveryRule`].
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum DiscoveryCondition {
    /// The device advertises exactly this local name, not a prefix of it.
    LocalName(&'static str),
    /// The device advertises this service.
    Service(Uuid),
}

impl DiscoveryCondition {
    /// Whether `advertisement` meets this condition.
    #[must_use]
    pub fn holds(&self, advertisement: &Advertisement<'_>) -> bool {
        match self {
            Self::LocalName(name) => advertisement.local_name == Some(*name),
            Self::Service(service) => advertisement.service_uuids.contains(service),
        }
    }
}

/// Conditions that must all hold. A client turns one rule into one system scan filter, which
/// holds one name and one service: a rule holds at most one condition of each kind.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct DiscoveryRule {
    /// The conditions, at least one, and at most one of each kind.
    pub conditions: &'static [DiscoveryCondition],
}

impl DiscoveryRule {
    /// Whether every condition holds for `advertisement`. A rule without conditions matches
    /// nothing, so that a malformed filter lists no device rather than every device.
    #[must_use]
    pub fn matches(&self, advertisement: &Advertisement<'_>) -> bool {
        !self.conditions.is_empty()
            && self.conditions.iter().all(|condition| condition.holds(advertisement))
    }
}

/// How a driver recognises its probe in advertisements, as data a client can hand to a system
/// scanner: the probe is recognised when any rule matches. It recognises the probe from the
/// advertising packet alone, so that passive scanners list what active ones list.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct DiscoveryFilter {
    /// The rules, at least one.
    pub rules: &'static [DiscoveryRule],
}

impl DiscoveryFilter {
    /// Whether any rule matches `advertisement`.
    #[must_use]
    pub fn matches(&self, advertisement: &Advertisement<'_>) -> bool {
        self.rules.iter().any(|rule| rule.matches(advertisement))
    }
}

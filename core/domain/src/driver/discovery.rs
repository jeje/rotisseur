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

// The discovery filter is written by hand: Bluetooth crates either parse raw advertising data,
// which the core never receives since each platform hands it a parsed advertisement, or wrap a
// platform scanner and need `std`. None evaluates a declarative filter without `std`.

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

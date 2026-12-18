//! Discovery: what a scan saw of a device, the filter a driver recognises its probe with, and the
//! core's scan rule.

use rotisseur_core::driver::{self, Driver, Uuid};

/// Manufacturer-specific data of an advertisement.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ManufacturerData {
    /// Company identifier assigned by the Bluetooth SIG.
    pub company_id: u16,
    /// The bytes after the company identifier.
    pub data: Vec<u8>,
}

/// What a scan saw of one device: its advertising packet alone from a passive scan, or merged with
/// its scan response from an active one.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Advertisement {
    /// Advertised local name.
    pub local_name: Option<String>,
    /// Advertised service UUIDs, each in its 128-bit form: a client widens a 16- or 32-bit UUID
    /// with the Bluetooth base UUID, `0000xxxx-0000-1000-8000-00805f9b34fb`, before passing it.
    pub service_uuids: Vec<Uuid>,
    /// Manufacturer-specific data.
    pub manufacturer_data: Vec<ManufacturerData>,
}

/// One condition of a [`DiscoveryRule`].
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum DiscoveryCondition {
    /// The device advertises exactly this local name, not a prefix of it.
    LocalName {
        /// The name.
        name: String,
    },
    /// The device advertises this service.
    Service {
        /// The service.
        uuid: Uuid,
    },
}

/// Conditions that must all hold. A client turns one rule into one system scan filter, which
/// holds one name and one service: a rule holds at most one condition of each kind.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct DiscoveryRule {
    /// The conditions, at least one, and at most one of each kind.
    pub conditions: Vec<DiscoveryCondition>,
}

/// How a driver recognises its probe in advertisements, as data a client hands to a system
/// scanner: the probe is recognised when any rule matches. It recognises the probe from the
/// advertising packet alone, so that passive scanners list what active ones list.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct DiscoveryFilter {
    /// The rules, at least one.
    pub rules: Vec<DiscoveryRule>,
}

impl From<&driver::ManufacturerData<'_>> for ManufacturerData {
    fn from(value: &driver::ManufacturerData<'_>) -> Self {
        let driver::ManufacturerData { company_id, data } = *value;
        Self { company_id, data: data.to_vec() }
    }
}

impl From<&driver::Advertisement<'_>> for Advertisement {
    fn from(value: &driver::Advertisement<'_>) -> Self {
        let driver::Advertisement { local_name, service_uuids, manufacturer_data } = *value;
        Self {
            local_name: local_name.map(String::from),
            service_uuids: service_uuids.to_vec(),
            manufacturer_data: manufacturer_data.iter().map(ManufacturerData::from).collect(),
        }
    }
}

impl From<&driver::DiscoveryCondition> for DiscoveryCondition {
    fn from(value: &driver::DiscoveryCondition) -> Self {
        match *value {
            driver::DiscoveryCondition::LocalName(name) => Self::LocalName { name: name.into() },
            driver::DiscoveryCondition::Service(uuid) => Self::Service { uuid },
        }
    }
}

impl From<&driver::DiscoveryRule> for DiscoveryRule {
    fn from(value: &driver::DiscoveryRule) -> Self {
        let driver::DiscoveryRule { conditions } = *value;
        Self { conditions: conditions.iter().map(DiscoveryCondition::from).collect() }
    }
}

impl From<&driver::DiscoveryFilter> for DiscoveryFilter {
    fn from(value: &driver::DiscoveryFilter) -> Self {
        let driver::DiscoveryFilter { rules } = *value;
        Self { rules: rules.iter().map(DiscoveryRule::from).collect() }
    }
}

/// The key of the driver for the device behind `advertisement`, with the core's scan rule: when
/// exactly one driver's discovery filter matches it. A device that no filter matches, or that two
/// match, has none.
#[uniffi::export]
#[must_use]
#[expect(clippy::needless_pass_by_value, reason = "UniFFI hands a record to Rust by value")]
pub fn claimant(advertisement: Advertisement) -> Option<String> {
    let Advertisement { local_name, service_uuids, manufacturer_data } = &advertisement;
    let manufacturer_data: Vec<driver::ManufacturerData<'_>> = manufacturer_data
        .iter()
        .map(|ManufacturerData { company_id, data }| driver::ManufacturerData {
            company_id: *company_id,
            data,
        })
        .collect();
    let advertisement = driver::Advertisement {
        local_name: local_name.as_deref(),
        service_uuids,
        manufacturer_data: &manufacturer_data,
    };
    rotisseur_core::claimant(&advertisement).map(|driver| driver.key().to_owned())
}

//! The registered drivers, as data: what a client scans for, filters on and runs once connected.

use rotisseur_core::driver::{self, Driver, Uuid};
use rotisseur_core::{AnyDriver, DRIVERS, model};

use crate::DiscoveryFilter;

/// A value a probe can provide. Core temperature is always provided.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum Capability {
    /// Core temperature.
    Core,
    /// Ambient temperature, around the food.
    Ambient,
    /// Target core temperature.
    Target,
    /// Remaining time, estimated by the probe.
    RemainingTime,
    /// Elapsed cooking time.
    ElapsedTime,
    /// Battery level.
    Battery,
    /// Radio signal strength.
    Signal,
}

/// A characteristic, with the service a client looks it up in.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Record)]
pub struct CharacteristicId {
    /// The service that holds the characteristic.
    pub service: Uuid,
    /// The characteristic.
    pub characteristic: Uuid,
}

/// One step of a connection script: a read, a subscription, or a write of the fixed bytes the
/// driver carries. No driver can request bonding or write other bytes, so no client is ever asked
/// to.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum GattOperation {
    /// Read the characteristic once.
    Read {
        /// The characteristic.
        characteristic: CharacteristicId,
    },
    /// Subscribe to its notifications.
    Subscribe {
        /// The characteristic.
        characteristic: CharacteristicId,
    },
    /// Write these exact bytes, with response, and wait for the write to be acknowledged before
    /// the next step.
    Write {
        /// The characteristic.
        characteristic: CharacteristicId,
        /// The bytes, one of the frames the probe's protocol document lists.
        value: Vec<u8>,
    },
}

/// A registered probe type: how it is recognised, and how to connect to it.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct DriverInfo {
    /// The driver's key: kebab-case, the name of its folder under `probes/`. A client saves a
    /// probe under it, so it never changes and is never given to another driver.
    pub key: String,
    /// The probe's name, for people. Unlike the key, it may change.
    pub name: String,
    /// The values this probe provides, in display order.
    pub capabilities: Vec<Capability>,
    /// How the probe is recognised in advertisements.
    pub discovery_filter: DiscoveryFilter,
    /// The operations a client performs, in order, once connected.
    pub connection_script: Vec<GattOperation>,
}

impl From<model::Capability> for Capability {
    fn from(value: model::Capability) -> Self {
        match value {
            model::Capability::Core => Self::Core,
            model::Capability::Ambient => Self::Ambient,
            model::Capability::Target => Self::Target,
            model::Capability::RemainingTime => Self::RemainingTime,
            model::Capability::ElapsedTime => Self::ElapsedTime,
            model::Capability::Battery => Self::Battery,
            model::Capability::Signal => Self::Signal,
        }
    }
}

impl From<driver::CharacteristicId> for CharacteristicId {
    fn from(value: driver::CharacteristicId) -> Self {
        let driver::CharacteristicId { service, characteristic } = value;
        Self { service, characteristic }
    }
}

impl From<&driver::GattOperation> for GattOperation {
    fn from(value: &driver::GattOperation) -> Self {
        match *value {
            driver::GattOperation::Read(id) => Self::Read { characteristic: id.into() },
            driver::GattOperation::Subscribe(id) => Self::Subscribe { characteristic: id.into() },
            driver::GattOperation::Write(id, bytes) => {
                Self::Write { characteristic: id.into(), value: bytes.to_vec() }
            }
        }
    }
}

impl From<&AnyDriver> for DriverInfo {
    fn from(value: &AnyDriver) -> Self {
        Self {
            key: value.key().into(),
            name: value.name().into(),
            capabilities: value.capabilities().iter().map(Capability::from).collect(),
            discovery_filter: (&value.discovery_filter()).into(),
            connection_script: value.connection_script().iter().map(GattOperation::from).collect(),
        }
    }
}

/// Every registered driver, in the core's order.
#[uniffi::export]
#[must_use]
pub fn drivers() -> Vec<DriverInfo> {
    DRIVERS.iter().map(DriverInfo::from).collect()
}

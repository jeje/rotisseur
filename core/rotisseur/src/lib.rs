//! Rotisseur's shared core: the brand-free model, the driver contract, every driver, the cook
//! progress rules, the link state, the cook events, the probe listing, a gateway's rules, the relay
//! that rebuilds a probe from a gateway's event stream, and the raw frame log.
//! Clients use this crate; it is the only one that knows every driver.

#![no_std]

pub mod frame_log;
pub mod gateway;
pub mod listing;
pub mod relay;

pub use rotisseur_domain::{
    cook_events, cook_progress, driver, frame_problems, link, model, signal,
};
pub use rotisseur_thermomix_sensor as thermomix_sensor;
pub use rotisseur_thermopro_tp904 as thermopro_tp904;

use core::ffi::CStr;

use rotisseur_domain::driver::{
    Advertisement, Disconnection, DiscoveryFilter, Driver, FrameContent, FrameError, GattOperation,
    Session, Uuid,
};
use rotisseur_domain::model::{Capabilities, Snapshot, Timestamp};
use rotisseur_thermomix_sensor::{ThermomixSensor, ThermomixSensorSession};
use rotisseur_thermopro_tp904::{ThermoproTp904, ThermoproTp904Session};

/// Every supported probe type, behind one type: clients scan, connect and decode without naming a
/// driver. Adding a probe adds a variant here and in [`AnySession`].
#[derive(Debug, Clone, Copy)]
pub enum AnyDriver {
    /// The Thermomix Sensor, through its charger.
    ThermomixSensor(ThermomixSensor),
    /// The ThermoPro TP904 and its two wired probes.
    ThermoproTp904(ThermoproTp904),
}

/// A session of any supported probe type, opened by [`AnyDriver::open_session`].
#[derive(Debug, Clone)]
pub enum AnySession {
    /// A connection to a Thermomix Sensor charger.
    ThermomixSensor(ThermomixSensorSession),
    /// A connection to a ThermoPro TP904.
    ThermoproTp904(ThermoproTp904Session),
}

/// Every supported probe type.
pub static DRIVERS: [AnyDriver; 2] =
    [AnyDriver::ThermomixSensor(ThermomixSensor), AnyDriver::ThermoproTp904(ThermoproTp904)];

impl AnyDriver {
    /// The driver's key as a nul-terminated string, for firmware in C: the text of
    /// [`Driver::key`].
    #[must_use]
    pub const fn key_name(&self) -> &'static CStr {
        match self {
            Self::ThermomixSensor(_) => c"thermomix-sensor",
            Self::ThermoproTp904(_) => c"thermopro-tp904",
        }
    }
}

impl Driver for AnyDriver {
    type Session = AnySession;

    fn key(&self) -> &'static str {
        match self {
            Self::ThermomixSensor(driver) => driver.key(),
            Self::ThermoproTp904(driver) => driver.key(),
        }
    }

    fn name(&self) -> &'static str {
        match self {
            Self::ThermomixSensor(driver) => driver.name(),
            Self::ThermoproTp904(driver) => driver.name(),
        }
    }

    fn short_name(&self) -> &'static str {
        match self {
            Self::ThermomixSensor(driver) => driver.short_name(),
            Self::ThermoproTp904(driver) => driver.short_name(),
        }
    }

    fn capabilities(&self) -> Capabilities {
        match self {
            Self::ThermomixSensor(driver) => driver.capabilities(),
            Self::ThermoproTp904(driver) => driver.capabilities(),
        }
    }

    fn discovery_filter(&self) -> DiscoveryFilter {
        match self {
            Self::ThermomixSensor(driver) => driver.discovery_filter(),
            Self::ThermoproTp904(driver) => driver.discovery_filter(),
        }
    }

    fn connection_script(&self) -> &'static [GattOperation] {
        match self {
            Self::ThermomixSensor(driver) => driver.connection_script(),
            Self::ThermoproTp904(driver) => driver.connection_script(),
        }
    }

    fn characteristic_names(&self) -> &'static [(&'static str, Uuid)] {
        match self {
            Self::ThermomixSensor(driver) => driver.characteristic_names(),
            Self::ThermoproTp904(driver) => driver.characteristic_names(),
        }
    }

    fn frame_content(&self, characteristic: Uuid) -> Option<FrameContent> {
        match self {
            Self::ThermomixSensor(driver) => driver.frame_content(characteristic),
            Self::ThermoproTp904(driver) => driver.frame_content(characteristic),
        }
    }

    fn silent_after_millis(&self) -> u64 {
        match self {
            Self::ThermomixSensor(driver) => driver.silent_after_millis(),
            Self::ThermoproTp904(driver) => driver.silent_after_millis(),
        }
    }

    fn open_session(&self) -> AnySession {
        match self {
            Self::ThermomixSensor(driver) => AnySession::ThermomixSensor(driver.open_session()),
            Self::ThermoproTp904(driver) => AnySession::ThermoproTp904(driver.open_session()),
        }
    }
}

impl Session for AnySession {
    fn on_frame(
        &mut self,
        characteristic: Uuid,
        value: &[u8],
        at: Timestamp,
    ) -> Result<(), FrameError> {
        match self {
            Self::ThermomixSensor(session) => session.on_frame(characteristic, value, at),
            Self::ThermoproTp904(session) => session.on_frame(characteristic, value, at),
        }
    }

    fn on_disconnected(&mut self, at: Timestamp) -> Disconnection {
        match self {
            Self::ThermomixSensor(session) => session.on_disconnected(at),
            Self::ThermoproTp904(session) => session.on_disconnected(at),
        }
    }

    fn snapshot(&self) -> &Snapshot {
        match self {
            Self::ThermomixSensor(session) => session.snapshot(),
            Self::ThermoproTp904(session) => session.snapshot(),
        }
    }
}

/// The driver for the device behind `advertisement`, when exactly one driver's discovery filter
/// matches it. A device that no filter matches, or that two match, is not listed: connecting with
/// the wrong driver would decode its frames as another probe's.
#[must_use]
pub fn claimant(advertisement: &Advertisement<'_>) -> Option<AnyDriver> {
    let mut claimants =
        DRIVERS.iter().filter(|driver| driver.discovery_filter().matches(advertisement));
    match (claimants.next(), claimants.next()) {
        (Some(driver), None) => Some(*driver),
        _ => None,
    }
}

//! The contract every probe driver fulfils: how its probe is recognised, how a client connects to
//! it read-only, and how its frames become the brand-free model.
//!
//! The contract has no way to write to a probe or to request bonding: no driver can do either. A
//! probe that requires a write brings it into the contract, with the section of its protocol
//! document that describes it.

mod discovery;

use crate::model::{Capabilities, Snapshot, Timestamp};
pub use discovery::{
    Advertisement, AdvertisingPacket, DiscoveryCondition, DiscoveryFilter, DiscoveryRule,
    MAX_MANUFACTURER_DATA, MAX_SERVICE_UUIDS, ManufacturerData,
};

/// A Bluetooth UUID, from the `uuid` crate that Bluetooth libraries share. Constants are written
/// with [`uuid!`], which checks them at compile time.
pub use uuid::{Uuid, uuid};

/// A characteristic, with the service a client looks it up in.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct CharacteristicId {
    /// The service that holds the characteristic.
    pub service: Uuid,
    /// The characteristic.
    pub characteristic: Uuid,
}

/// One step of a connection script: reads and subscriptions only.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum GattOperation {
    /// Read the characteristic once.
    Read(CharacteristicId),
    /// Subscribe to its notifications.
    Subscribe(CharacteristicId),
}

/// Why a frame was dropped. The previous values remain.
#[derive(Debug, Clone, Copy, PartialEq, Eq, thiserror::Error)]
pub enum FrameError {
    /// The frame does not have the length its characteristic defines.
    #[error("frame has {actual} bytes, {expected} expected")]
    WrongLength {
        /// The length the characteristic defines.
        expected: usize,
        /// The length received.
        actual: usize,
    },
    /// The frame's checksum does not match its content.
    #[error("frame checksum does not match")]
    BadChecksum,
}

/// How a connection ended.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Disconnection {
    /// The probe was docked, and the charger closed the link as it does then: not a failure.
    ProbeDocked,
    /// The link was lost.
    Lost,
}

/// A probe type: how it is recognised, how to connect to it, and the sessions that decode it.
pub trait Driver {
    /// One connection to this probe.
    type Session: Session;

    /// The driver's key: kebab-case, the name of its folder under `probes/`. A client saves a
    /// probe under it, so it never changes and is never given to another driver.
    fn key(&self) -> &'static str;

    /// The probe's name, for people. Unlike the key, it may change.
    fn name(&self) -> &'static str;

    /// The values this probe provides.
    fn capabilities(&self) -> Capabilities;

    /// How the probe is recognised in advertisements.
    fn discovery_filter(&self) -> DiscoveryFilter;

    /// The operations a client performs, in order, once connected.
    fn connection_script(&self) -> &'static [GattOperation];

    /// How long, in milliseconds, a connection may go without new readings from the probe before
    /// it counts as silent. Longer than any gap between two new readings in the recordings of the
    /// probe while it stays within reach, so that a quiet probe is told from a lost one the same
    /// way on every client.
    fn silent_after_millis(&self) -> u64;

    /// A session for one connection, opened before the connection script runs.
    fn open_session(&self) -> Self::Session;
}

/// One connection to a probe: frames in, the brand-free model out.
pub trait Session {
    /// Decodes a frame received from `characteristic` at `at`. A frame the driver does not use
    /// is ignored. A damaged frame is dropped with an error, and the previous values remain.
    ///
    /// # Errors
    ///
    /// [`FrameError`] when the frame is damaged.
    fn on_frame(
        &mut self,
        characteristic: Uuid,
        value: &[u8],
        at: Timestamp,
    ) -> Result<(), FrameError>;

    /// Records the end of the connection and says whether it was expected.
    fn on_disconnected(&mut self, at: Timestamp) -> Disconnection;

    /// The latest values.
    fn snapshot(&self) -> &Snapshot;
}

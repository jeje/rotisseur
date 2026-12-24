//! The contract every probe driver fulfils: how its probe is recognised, how a client connects to
//! it, and how its frames become the brand-free model.
//!
//! The contract has no way to request bonding, and its only write is of fixed bytes: a driver
//! writes nothing but the frames its probe's protocol document lists, with how they were learned.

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

/// One step of a connection script: a read, a subscription, or a write of fixed bytes.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum GattOperation {
    /// Read the characteristic once.
    Read(CharacteristicId),
    /// Subscribe to its notifications.
    Subscribe(CharacteristicId),
    /// Write these exact bytes to the characteristic, with response, and wait for the write to be
    /// acknowledged before the next step. The bytes are one of the frames the probe's protocol
    /// document lists.
    Write(CharacteristicId, &'static [u8]),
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

impl FrameError {
    /// The short code a person passes on to the developer: `F1` for a frame of the wrong length,
    /// `F2` for a damaged one. Stable: `docs/PROBLEM-CODES.md` lists them.
    #[must_use]
    pub const fn code(&self) -> &'static str {
        match self {
            Self::WrongLength { .. } => "F1",
            Self::BadChecksum => "F2",
        }
    }
}

/// What the frames of a characteristic carry, without a brand: frame problems are counted for
/// each content apart (see [`crate::frame_problems`]).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, PartialOrd, Ord)]
pub enum FrameContent {
    /// The probe's temperatures.
    Temperatures,
    /// Where the cook stands: its state, its times, the probe's signal.
    CookStatus,
    /// How the cook is set: its target.
    CookSetup,
    /// The battery level.
    Battery,
}

impl FrameContent {
    /// Every content, in the order a tie between frame problems goes by.
    pub const ALL: [Self; 4] =
        [Self::Temperatures, Self::CookStatus, Self::CookSetup, Self::Battery];

    /// Its name in a problem code: lower case, in English, the same in every language.
    #[must_use]
    pub const fn name(self) -> &'static str {
        match self {
            Self::Temperatures => "temperatures",
            Self::CookStatus => "status",
            Self::CookSetup => "setup",
            Self::Battery => "battery",
        }
    }
}

/// How a connection ended.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Disconnection {
    /// The probe was docked, and the charger closed the link as it does then: not a failure.
    ProbeDocked,
    /// The link was lost.
    Lost,
    /// The device refused the driver's login, and the connection ended: a failure that
    /// reconnecting with the same login does not mend.
    LoginRefused,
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

    /// The probe's name where little room is left, as at the top of a watch's screen: the word a
    /// person knows the probe by, such as "Thermomix" for the Thermomix Sensor. The name itself by
    /// default.
    fn short_name(&self) -> &'static str {
        self.name()
    }

    /// The values this probe provides.
    fn capabilities(&self) -> Capabilities;

    /// How the probe is recognised in advertisements.
    fn discovery_filter(&self) -> DiscoveryFilter;

    /// The operations a client performs, in order, once connected.
    fn connection_script(&self) -> &'static [GattOperation];

    /// Each characteristic the driver knows, with the name the protocol document gives it: at
    /// least every characteristic of the connection script and every one with a frame content,
    /// none given twice. A client names a frame's characteristic with it in a diagnostic or a
    /// recording; a name holds no character that JSON escapes.
    fn characteristic_names(&self) -> &'static [(&'static str, Uuid)];

    /// What the frames of `characteristic` carry, or `None` for a characteristic the driver does
    /// not decode: its frames neither count towards a frame problem nor clear one. Every
    /// characteristic the sessions decode has a content.
    fn frame_content(&self, characteristic: Uuid) -> Option<FrameContent>;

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

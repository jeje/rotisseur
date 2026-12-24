//! A probe session opened by driver key: frames and disconnections in, snapshots out.

use std::sync::{Mutex, MutexGuard, PoisonError};

use rotisseur_core::driver::{self, Driver, Session, Uuid};
use rotisseur_core::model::Timestamp;
use rotisseur_core::{AnySession, DRIVERS};

use crate::Snapshot;

/// Why a session could not be opened.
#[derive(Debug, Clone, PartialEq, Eq, thiserror::Error, uniffi::Error)]
pub enum BindingError {
    /// No registered driver has this key, for instance a saved probe whose driver was retired.
    #[error("no registered driver has the key {key}")]
    UnknownDriver {
        /// The key asked for.
        key: String,
    },
}

/// Why a frame was dropped. The previous values remain.
#[derive(Debug, Clone, Copy, PartialEq, Eq, thiserror::Error, uniffi::Error)]
pub enum FrameError {
    /// The frame does not have the length its characteristic defines.
    #[error("frame has {actual} bytes, {expected} expected")]
    WrongLength {
        /// The length the characteristic defines.
        expected: u64,
        /// The length received.
        actual: u64,
    },
    /// The frame's checksum does not match its content.
    #[error("frame checksum does not match")]
    BadChecksum,
}

/// How a connection ended.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum Disconnection {
    /// The probe was docked, and the charger closed the link as it does then: not a failure.
    ProbeDocked,
    /// The link was lost.
    Lost,
    /// The device refused the driver's login, and the connection ended: a failure that
    /// reconnecting with the same login does not mend.
    LoginRefused,
}

impl From<driver::FrameError> for FrameError {
    fn from(value: driver::FrameError) -> Self {
        // A frame length always fits: no target has a `usize` wider than 64 bits.
        let length = |bytes: usize| u64::try_from(bytes).unwrap_or(u64::MAX);
        match value {
            driver::FrameError::WrongLength { expected, actual } => {
                Self::WrongLength { expected: length(expected), actual: length(actual) }
            }
            driver::FrameError::BadChecksum => Self::BadChecksum,
        }
    }
}

impl From<driver::Disconnection> for Disconnection {
    fn from(value: driver::Disconnection) -> Self {
        match value {
            driver::Disconnection::ProbeDocked => Self::ProbeDocked,
            driver::Disconnection::Lost => Self::Lost,
            driver::Disconnection::LoginRefused => Self::LoginRefused,
        }
    }
}

/// One connection to a probe, decoded by the driver its key names. A client may call it from any
/// thread: calls on one session run one at a time.
///
/// Every time is the client's, in milliseconds on a monotonic clock that keeps counting while the
/// device sleeps, such as Android's `SystemClock.elapsedRealtime()`. The session reads no clock.
#[derive(Debug, uniffi::Object)]
pub struct ProbeSession {
    session: Mutex<AnySession>,
}

impl ProbeSession {
    /// The session, even after a call panicked while holding it: it holds plain data, which a
    /// panic leaves as valid as any other value.
    fn session(&self) -> MutexGuard<'_, AnySession> {
        self.session.lock().unwrap_or_else(PoisonError::into_inner)
    }
}

#[uniffi::export]
impl ProbeSession {
    /// A session of the driver whose key is `driver_key`, as [`crate::drivers`] and
    /// [`crate::claimant`] give it.
    ///
    /// # Errors
    ///
    /// [`BindingError::UnknownDriver`] when no registered driver has this key.
    #[uniffi::constructor]
    pub fn new(driver_key: String) -> Result<Self, BindingError> {
        match DRIVERS.iter().find(|driver| driver.key() == driver_key) {
            Some(driver) => Ok(Self { session: Mutex::new(driver.open_session()) }),
            None => Err(BindingError::UnknownDriver { key: driver_key }),
        }
    }

    /// Decodes a frame received from `characteristic` at `at_millis`. A frame the driver does not
    /// use is ignored.
    ///
    /// # Errors
    ///
    /// [`FrameError`] when the frame is damaged: it is dropped, and the previous values remain.
    #[expect(clippy::needless_pass_by_value, reason = "UniFFI hands the bytes to Rust by value")]
    pub fn on_frame(
        &self,
        characteristic: Uuid,
        value: Vec<u8>,
        at_millis: u64,
    ) -> Result<(), FrameError> {
        self.session()
            .on_frame(characteristic, &value, Timestamp::from_millis(at_millis))
            .map_err(FrameError::from)
    }

    /// Records the end of the connection at `at_millis`, and says whether it was expected.
    pub fn on_disconnected(&self, at_millis: u64) -> Disconnection {
        self.session().on_disconnected(Timestamp::from_millis(at_millis)).into()
    }

    /// The latest values.
    #[must_use]
    pub fn snapshot(&self) -> Snapshot {
        self.session().snapshot().into()
    }
}

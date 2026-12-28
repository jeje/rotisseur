//! The raw frame log, for a client that writes it to its system log.

use std::sync::{Mutex, MutexGuard, PoisonError};

use rotisseur_core::driver::Uuid;
use rotisseur_core::frame_log;
use rotisseur_core::model::Timestamp;

/// The frame log of one probe a client follows, across its connections: the core's lines, as
/// text. Whether to write them, and where, is the client's decision; it gives the log each
/// connection even while it writes no line, since the first one is the log's origin. A client may
/// call it from any thread: calls on one frame log run one at a time.
///
/// Every time is the client's, in milliseconds on the monotonic clock it gives the probe monitor.
#[derive(Debug, uniffi::Object)]
pub struct FrameLog {
    log: Mutex<frame_log::FrameLog>,
}

impl FrameLog {
    /// The log, even after a call panicked while holding it: it holds plain data, which a panic
    /// leaves as valid as any other value.
    fn log(&self) -> MutexGuard<'_, frame_log::FrameLog> {
        self.log.lock().unwrap_or_else(PoisonError::into_inner)
    }
}

#[uniffi::export]
impl FrameLog {
    /// The frame log of a probe that the driver whose key is `driver_key` decodes. A key no driver
    /// has gives a log that writes every characteristic as its UUID.
    #[uniffi::constructor]
    #[must_use]
    #[expect(clippy::needless_pass_by_value, reason = "UniFFI hands the key to Rust by value")]
    pub fn new(driver_key: String) -> Self {
        Self { log: Mutex::new(frame_log::FrameLog::for_driver(&driver_key)) }
    }

    /// The line of the link connecting at `at_millis`.
    pub fn connected(&self, at_millis: u64) -> String {
        self.log().connected(Timestamp::from_millis(at_millis)).to_string()
    }

    /// The line of the link ending at `at_millis`.
    pub fn disconnected(&self, at_millis: u64) -> String {
        self.log().disconnected(Timestamp::from_millis(at_millis)).to_string()
    }

    /// The line of the device granting `mtu` at `at_millis`.
    pub fn mtu(&self, mtu: u16, at_millis: u64) -> String {
        self.log().mtu(mtu, Timestamp::from_millis(at_millis)).to_string()
    }

    /// The line of `value`, received from `characteristic` at `at_millis`.
    #[expect(clippy::needless_pass_by_value, reason = "UniFFI hands the bytes to Rust by value")]
    pub fn frame(&self, characteristic: Uuid, value: Vec<u8>, at_millis: u64) -> String {
        self.log().frame(characteristic, &value, Timestamp::from_millis(at_millis)).to_string()
    }
}

//! The raw frame log: one JSON line per frame a client receives, and one per link event, so that
//! the maintainer settles a protocol question from the frames of a real cook rather than from what
//! the app showed. Every client writes the same lines; where they go, and whether they are written
//! at all, is the client's decision.
//!
//! A line holds the time since the link first connected, never a time of day, and no address,
//! device name or serial: `{"t":547.215,"char":"EstimatorCookStatus","len":31,"hex":"…"}`.

use core::fmt::{self, Display, Formatter};

use rotisseur_domain::driver::{Driver, Uuid};
use rotisseur_domain::model::Timestamp;

use crate::DRIVERS;

/// The lines of one probe's link, timed from its first event. Its clock readings come from the
/// client, from a clock the time of day does not move, the one the client gives the sessions.
#[derive(Debug, Clone)]
pub struct FrameLog {
    names: &'static [(&'static str, Uuid)],
    origin: Option<Timestamp>,
}

impl FrameLog {
    /// A log that names characteristics with `names`, as [`Driver::characteristic_names`] gives
    /// them.
    #[must_use]
    pub const fn new(names: &'static [(&'static str, Uuid)]) -> Self {
        Self { names, origin: None }
    }

    /// A log for the driver saved under `key`. A key no driver has gives a log that writes every
    /// characteristic as its UUID.
    #[must_use]
    pub fn for_driver(key: &str) -> Self {
        let names = DRIVERS
            .iter()
            .find(|driver| driver.key() == key)
            .map_or(&[][..], Driver::characteristic_names);
        Self::new(names)
    }

    /// The line of the link connecting at `at`. The first event of the log sets its origin, so a
    /// client gives the log each connection even while it writes no line.
    pub fn connected(&mut self, at: Timestamp) -> Line<'static> {
        self.line(at, LineKind::Connected)
    }

    /// The line of the link ending at `at`.
    pub fn disconnected(&mut self, at: Timestamp) -> Line<'static> {
        self.line(at, LineKind::Disconnected)
    }

    /// The line of the device granting `mtu` at `at`.
    pub fn mtu(&mut self, mtu: u16, at: Timestamp) -> Line<'static> {
        self.line(at, LineKind::Mtu(mtu))
    }

    /// The line of `value`, received from `characteristic` at `at`.
    pub fn frame<'a>(&mut self, characteristic: Uuid, value: &'a [u8], at: Timestamp) -> Line<'a> {
        let characteristic = self
            .names
            .iter()
            .find(|(_, uuid)| *uuid == characteristic)
            .map_or(Characteristic::Unnamed(characteristic), |(name, _)| {
                Characteristic::Named(name)
            });
        self.line(at, LineKind::Frame { characteristic, value })
    }

    fn line<'a>(&mut self, at: Timestamp, kind: LineKind<'a>) -> Line<'a> {
        let origin = *self.origin.get_or_insert(at);
        Line { millis: at.millis_since(origin), kind }
    }
}

/// One line of the log. Shown, it is the line's JSON object, without a line break.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Line<'a> {
    millis: u64,
    kind: LineKind<'a>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum LineKind<'a> {
    Connected,
    Disconnected,
    Mtu(u16),
    Frame { characteristic: Characteristic, value: &'a [u8] },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Characteristic {
    Named(&'static str),
    Unnamed(Uuid),
}

impl Display for Line<'_> {
    fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
        write!(f, "{{\"t\":{}.{:03},", self.millis / 1000, self.millis % 1000)?;
        match self.kind {
            LineKind::Connected => f.write_str("\"event\":\"connected\"")?,
            LineKind::Disconnected => f.write_str("\"event\":\"disconnected\"")?,
            LineKind::Mtu(mtu) => write!(f, "\"event\":\"mtu\",\"mtu\":{mtu}")?,
            LineKind::Frame { characteristic, value } => {
                match characteristic {
                    Characteristic::Named(name) => write!(f, "\"char\":\"{name}\"")?,
                    Characteristic::Unnamed(uuid) => write!(f, "\"char\":\"{uuid}\"")?,
                }
                write!(f, ",\"len\":{},\"hex\":\"", value.len())?;
                value.iter().try_for_each(|byte| write!(f, "{byte:02x}"))?;
                f.write_str("\"")?;
            }
        }
        f.write_str("}")
    }
}

//! Whether a probe is heard, across connections, and why not when it is not: not yet, silent on
//! an open connection, lost, or docked, with the time it was last heard. The same on every client.
//!
//! The probe is heard when a frame brings new readings from it: a channel measured by the probe,
//! received again, even at the same value. A damaged frame, or one from the charger alone, does not
//! count: a charger may answer on its own while its probe is out of reach. Whether a frame brings
//! readings is the driver's call, from its probe's protocol; this module reads the snapshot only,
//! and names no driver.
//!
//! It keeps two clocks. [`LinkTracker::last_heard`] spans connections, for a client that measures
//! how long the probe has gone unheard however often it reconnects. [`LinkState::Silent`] counts
//! per connection, from its opening or its last new readings, for a client that drops a connection
//! that stays silent. The threshold is the driver's ([`Driver::silent_after_millis`]).
//!
//! The state is computed from the times the client gives, never from a clock of its own. Those come
//! from a monotonic clock (see [`Timestamp`]).

use crate::driver::{Disconnection, Driver};
use crate::model::{Snapshot, Timestamp};

/// Whether the probe is heard, and why not when it is not.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum LinkState {
    /// The probe has not been heard yet: no connection has ended, and the open one, if any, has
    /// not turned silent.
    Waiting,
    /// A connection is open and has brought new readings within the driver's silence threshold.
    Connected,
    /// A connection is open and has brought no new readings for the driver's silence threshold,
    /// counted from `since`, and the probe is not reported docked on it. A client may drop it.
    Silent {
        /// The later of the connection's opening and its last new readings.
        since: Timestamp,
    },
    /// The last connection ended without the probe reported docked or the login refused, and no
    /// connection has brought new readings since; the open one, if any, has not turned silent.
    Lost,
    /// The probe is reported in its charger, on the open connection or by the end of the last
    /// one, and no connection has brought new readings since. The end of a cook, never a failure.
    Docked,
    /// The device refused the driver's login, on the open connection or on the last one, and no
    /// connection has brought new readings since. A failure that reconnecting does not mend.
    LoginRefused,
}

/// The open connection, as far as the link is concerned.
#[derive(Debug, Clone, Copy)]
struct Connection {
    /// When it opened.
    opened: Timestamp,
    /// Whether its latest snapshot reports the probe in its charger.
    docked: bool,
    /// Whether its latest snapshot reports the login refused.
    login_refused: bool,
}

/// Follows the link with one probe across its connections.
///
/// The client calls [`on_connected`](Self::on_connected) when a connection opens,
/// [`update`](Self::update) with the session's snapshot after each frame,
/// [`on_disconnected`](Self::on_disconnected) with what the session returned when the connection
/// ends, and asks [`state`](Self::state) whenever it shows the link or acts on it.
#[derive(Debug, Clone)]
pub struct LinkTracker {
    /// The driver's silence threshold.
    silent_after_millis: u64,
    /// When the probe last brought new readings, across connections.
    last_heard: Option<Timestamp>,
    /// The open connection, if any.
    connection: Option<Connection>,
    /// How the last connection ended, if one has.
    last_ended: Option<Disconnection>,
}

impl LinkTracker {
    /// A link with a probe that `driver` decodes, before its first connection.
    #[must_use]
    pub fn new(driver: &impl Driver) -> Self {
        Self::with_silent_after(driver.silent_after_millis())
    }

    /// A link followed without a driver's session, before its first connection, that turns
    /// silent after `silent_after_millis` instead of the driver's threshold: a relay, whose
    /// readings come over a stream whose own pace sets how soon silence shows.
    #[must_use]
    pub const fn with_silent_after(silent_after_millis: u64) -> Self {
        Self { silent_after_millis, last_heard: None, connection: None, last_ended: None }
    }

    /// Records that a connection opened at `at`.
    pub const fn on_connected(&mut self, at: Timestamp) {
        self.connection = Some(Connection { opened: at, docked: false, login_refused: false });
    }

    /// Takes the session's snapshot after a frame, damaged or not. The probe is heard when the
    /// latest of its channels measured by the probe was received after it was last heard.
    pub fn update(&mut self, snapshot: &Snapshot) {
        let latest = snapshot
            .channels
            .iter()
            .filter(|channel| channel.measured_by_probe)
            .map(|channel| channel.received_at)
            .max();
        self.on_heard(latest, snapshot.docked == Some(true));
        if let Some(connection) = &mut self.connection {
            connection.login_refused = snapshot.login_refused;
        }
    }

    /// Takes what is known of the probe without its frames: that it was heard at `heard`, if at
    /// all, and whether it reads docked. A relay, which receives no frames, calls it in place of
    /// [`update`](Self::update).
    pub fn on_heard(&mut self, heard: Option<Timestamp>, docked: bool) {
        if heard > self.last_heard {
            self.last_heard = heard;
        }
        if let Some(connection) = &mut self.connection {
            connection.docked = docked;
        }
    }

    /// Records that the connection ended, as `disconnection` says.
    pub const fn on_disconnected(&mut self, disconnection: Disconnection) {
        self.connection = None;
        self.last_ended = Some(disconnection);
    }

    /// The state of the link at `now`. The first that holds wins: docked on the open connection, so
    /// that the probe's last readings before the charger closes the link never bring back
    /// [`Connected`](LinkState::Connected); then the login refused on it; then silent; then
    /// connected; then the state between connections, from how the last one ended.
    #[must_use]
    pub fn state(&self, now: Timestamp) -> LinkState {
        let Some(connection) = self.connection else {
            return self.between_connections();
        };
        if connection.docked {
            return LinkState::Docked;
        }
        if connection.login_refused {
            return LinkState::LoginRefused;
        }
        // Times are monotonic: readings heard since the opening came on this connection.
        let heard = self.last_heard.filter(|&at| at >= connection.opened);
        let since = heard.unwrap_or(connection.opened);
        if now.millis_since(since) >= self.silent_after_millis {
            LinkState::Silent { since }
        } else if heard.is_some() {
            LinkState::Connected
        } else {
            self.between_connections()
        }
    }

    /// When the probe last brought new readings, on any connection; `None` if it never has.
    #[must_use]
    pub const fn last_heard(&self) -> Option<Timestamp> {
        self.last_heard
    }

    /// The state that no open connection has changed.
    const fn between_connections(&self) -> LinkState {
        match self.last_ended {
            None => LinkState::Waiting,
            Some(Disconnection::ProbeDocked) => LinkState::Docked,
            Some(Disconnection::Lost) => LinkState::Lost,
            Some(Disconnection::LoginRefused) => LinkState::LoginRefused,
        }
    }
}

//! A probe monitor: one object per probe a client monitors, across its connections, that holds its
//! session, its link, its cook progress and its cook events, fed in the order the core asks for,
//! from the probe's frames or from a gateway's event stream.

use std::sync::{Mutex, MutexGuard, PoisonError};

use rotisseur_core::cook_events::{self, CookEvents};
use rotisseur_core::cook_progress::{self, CookProgress};
use rotisseur_core::driver::{self, Driver, Session, Uuid};
use rotisseur_core::frame_problems::{self, FrameHealth};
use rotisseur_core::link::{self, LinkTracker};
use rotisseur_core::model::{self, Timestamp};
use rotisseur_core::relay::{self, Relay};
use rotisseur_core::{AnyDriver, AnySession, DRIVERS};

use crate::event_stream::State;
use crate::{BindingError, Disconnection, FrameError, Snapshot};

/// Whether the probe is heard, and why not when it is not.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum LinkState {
    /// The probe has not been heard yet: no connection has ended, and the open one, if any, has
    /// not turned silent.
    Waiting,
    /// A connection is open and has brought new readings within the driver's silence threshold.
    Connected,
    /// A connection is open and has brought no new readings for the driver's silence threshold,
    /// counted from `since_millis`, and the probe is not reported docked on it. A client may drop
    /// it.
    Silent {
        /// The later of the connection's opening and its last new readings.
        since_millis: u64,
    },
    /// The last connection ended without the probe reported docked, and no connection has
    /// brought new readings since; the open one, if any, has not turned silent.
    Lost,
    /// The probe is reported in its charger, on the open connection or by the end of the last
    /// one, and no connection has brought new readings since. The end of a cook, never a failure.
    Docked,
}

impl From<link::LinkState> for LinkState {
    fn from(value: link::LinkState) -> Self {
        match value {
            link::LinkState::Waiting => Self::Waiting,
            link::LinkState::Connected => Self::Connected,
            link::LinkState::Silent { since } => Self::Silent { since_millis: since.millis() },
            link::LinkState::Lost => Self::Lost,
            link::LinkState::Docked => Self::Docked,
        }
    }
}

/// What the frames of a characteristic carry, which the core counts rejected frames by.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FrameContent {
    /// The temperatures alone.
    Temperatures,
    /// The cook status, with its temperatures and remaining time.
    CookStatus,
    /// The cook setup, with its target.
    CookSetup,
    /// The battery, and whether the probe is in its charger.
    Battery,
}

impl From<driver::FrameContent> for FrameContent {
    fn from(value: driver::FrameContent) -> Self {
        match value {
            driver::FrameContent::Temperatures => Self::Temperatures,
            driver::FrameContent::CookStatus => Self::CookStatus,
            driver::FrameContent::CookSetup => Self::CookSetup,
            driver::FrameContent::Battery => Self::Battery,
        }
    }
}

/// Why the frames of a frame problem were rejected.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum FrameProblemKind {
    /// The frames do not have the length their characteristic defines, as when they arrive cut
    /// short: code F1.
    WrongLength,
    /// The frames' checksum does not match their content, as when they arrive damaged: code F2.
    BadChecksum,
}

/// Frames of one content that the driver keeps rejecting, which a client shows as incomplete data
/// with its text, until a frame of that content is accepted.
#[derive(Debug, Clone, PartialEq, Eq, Hash, uniffi::Record)]
pub struct FrameProblem {
    /// The short code, F1 or F2, that never changes meaning.
    pub code: String,
    /// Why the latest frame was rejected.
    pub kind: FrameProblemKind,
    /// What the rejected frames carry.
    pub content: FrameContent,
    /// How many frames of that content were rejected in a row, three at least.
    pub rejected_in_a_row: u32,
    /// The code, the content and the count, as "F1 · status · 3": the same in every language,
    /// with no device address, serial or name, for a user to copy and report.
    pub text: String,
}

impl From<frame_problems::FrameProblem> for FrameProblem {
    fn from(value: frame_problems::FrameProblem) -> Self {
        Self {
            code: value.code().to_owned(),
            kind: match value.error {
                driver::FrameError::WrongLength { .. } => FrameProblemKind::WrongLength,
                driver::FrameError::BadChecksum => FrameProblemKind::BadChecksum,
            },
            content: value.content.into(),
            rejected_in_a_row: value.rejected_in_a_row,
            text: value.to_string(),
        }
    }
}

/// What a client shows for the remaining time.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum RemainingTime {
    /// No cook is under way: idle, target set, or a state the rules do not cover, before the
    /// target is reached.
    Inactive,
    /// Cooking, and the probe has no estimate yet.
    Estimating {
        /// Time since the cook entered the cooking state, in seconds.
        elapsed_cooking_seconds: Option<u32>,
    },
    /// "About N min" while estimates settle: N is a multiple of 5, never below 5.
    Approximate {
        /// Remaining minutes, rounded to the nearest 5.
        minutes: u32,
    },
    /// Minutes and seconds, counting down.
    Precise {
        /// Remaining seconds, rounded up.
        remaining_seconds: u32,
        /// Estimated end, on the client's monotonic clock: the current time plus the remaining
        /// time. A client shows it as a time of day by adding `ends_at_millis - now` to its wall
        /// clock.
        ends_at_millis: u64,
    },
    /// The target is reached: the cook is done. It stays done through the states that follow,
    /// such as resting, until a new cook starts.
    Done,
}

impl From<cook_progress::RemainingTime> for RemainingTime {
    fn from(value: cook_progress::RemainingTime) -> Self {
        use cook_progress::RemainingTime as Core;
        match value {
            Core::Inactive => Self::Inactive,
            Core::Estimating { elapsed_cooking_seconds } => {
                Self::Estimating { elapsed_cooking_seconds }
            }
            Core::Approximate { minutes } => Self::Approximate { minutes },
            Core::Precise { remaining_seconds, ends_at } => {
                Self::Precise { remaining_seconds, ends_at_millis: ends_at.millis() }
            }
            Core::Done => Self::Done,
        }
    }
}

/// What a cook came to, handed out when it ends.
#[derive(Debug, Clone, Copy, PartialEq, uniffi::Record)]
pub struct CookSummary {
    /// The last target the cook reported, in degrees Celsius: the status that ends a cook may
    /// report none.
    pub target_celsius: Option<f32>,
    /// Whether the cook was done when it ended: it reached its target, and was not taken back to
    /// cooking since.
    pub target_reached: bool,
    /// The probe's count from the start of cooking to the target, in seconds, when the cook was
    /// seen going from cooking to target reached.
    pub time_to_target_seconds: Option<u32>,
    /// The highest core temperature received from the start of cooking to the end, in degrees
    /// Celsius.
    pub peak_core_celsius: Option<f32>,
}

impl From<cook_events::CookSummary> for CookSummary {
    fn from(value: cook_events::CookSummary) -> Self {
        let cook_events::CookSummary {
            target_celsius,
            target_reached,
            time_to_target_seconds,
            peak_core_celsius,
        } = value;
        Self { target_celsius, target_reached, time_to_target_seconds, peak_core_celsius }
    }
}

/// A moment of a cook that calls for attention.
#[derive(Debug, Clone, Copy, PartialEq, uniffi::Enum)]
pub enum CookEvent {
    /// The cook reached its target.
    TargetReached,
    /// The probe has gone unheard for too long during a cook under way, and is not docked.
    ProbeLost,
    /// After a probe-lost event, the probe is heard again, docked, or its cook is no longer under
    /// way: the client withdraws its alert.
    ProbeFound,
    /// A cook that started cooking turned idle or ended.
    CookEnded {
        /// What the cook came to.
        summary: CookSummary,
    },
}

impl From<cook_events::CookEvent> for CookEvent {
    fn from(value: cook_events::CookEvent) -> Self {
        match value {
            cook_events::CookEvent::TargetReached => Self::TargetReached,
            cook_events::CookEvent::ProbeLost => Self::ProbeLost,
            cook_events::CookEvent::ProbeFound => Self::ProbeFound,
            cook_events::CookEvent::CookEnded(summary) => {
                Self::CookEnded { summary: summary.into() }
            }
        }
    }
}

/// Everything the core monitors for one probe.
#[derive(Debug)]
struct Monitored {
    /// The probe's driver, which opens a session for each connection.
    driver: &'static AnyDriver,
    /// The session of the open connection, if any.
    session: Option<AnySession>,
    /// The latest values: the open connection's once it has taken a frame, the last connection's
    /// before that, so that a client keeps showing them between connections.
    snapshot: model::Snapshot,
    link: LinkTracker,
    progress: CookProgress,
    events: CookEvents,
    /// The frames rejected in a row, by content, across connections.
    health: FrameHealth,
    source: Source,
}

impl Monitored {
    /// Whether the monitor follows the probe's frames, which the first of them settles.
    fn follows_frames(&mut self) -> bool {
        if matches!(self.source, Source::Unsettled) {
            self.source = Source::Frames;
        }
        matches!(self.source, Source::Frames)
    }

    fn open(&mut self, at: Timestamp) -> &mut AnySession {
        self.link.on_connected(at);
        self.session.insert(self.driver.open_session())
    }

    /// Takes the time `at` and returns the events it raised, on the stream's link once one has
    /// opened.
    fn tick(&mut self, at: Timestamp) -> Vec<CookEvent> {
        let link = self.source.stream().map_or(&self.link, |stream| stream.relay.link_tracker());
        self.events.tick(at, link).map(Into::into).collect()
    }
}

/// What a probe monitor follows: the first input settles it, for as long as the monitor lives.
#[derive(Debug)]
enum Source {
    /// Neither a frame nor a stream has come yet.
    Unsettled,
    /// The probe's frames: the values, the link and the frame problem are the monitor's own.
    Frames,
    /// A gateway's event stream: the values, the link and the frame problem are the relay's.
    Stream(Stream),
}

impl Source {
    const fn stream(&self) -> Option<&Stream> {
        match self {
            Self::Stream(stream) => Some(stream),
            Self::Unsettled | Self::Frames => None,
        }
    }

    const fn stream_mut(&mut self) -> Option<&mut Stream> {
        match self {
            Self::Stream(stream) => Some(stream),
            Self::Unsettled | Self::Frames => None,
        }
    }
}

/// A probe followed through a gateway's event stream.
#[derive(Debug)]
struct Stream {
    /// The device that carries the probe's entities, as the stream names it; `None` for the
    /// gateway's own device.
    device: Option<String>,
    /// The probe's values and link, kept across the streams of that device.
    relay: Relay,
}

/// One probe a client monitors, from the moment it starts monitoring it until it stops, across its
/// connections: its session, the link, the cook progress and the cook events, which it feeds in
/// the order the core asks for, so that no client repeats that order. A client may call it from
/// any thread: calls on one probe monitor run one at a time.
///
/// A probe monitor follows one source: the probe's frames, from
/// [`on_connected`](Self::on_connected), [`on_frame`](Self::on_frame) and
/// [`on_disconnected`](Self::on_disconnected), or a gateway's event stream, from
/// [`on_event_stream_opened`](Self::on_event_stream_opened) on. The first of them settles the
/// source for as long as the monitor lives, and a call that brings the other changes nothing: a
/// client that turns to another source starts another monitor.
///
/// Every time is the client's, in milliseconds on a monotonic clock that keeps counting while the
/// device sleeps, such as Android's `SystemClock.elapsedRealtime()`. The probe monitor reads no
/// clock: the client calls [`tick`](Self::tick) on its timer, every second for example, since
/// only the timer brings the time once the probe goes quiet.
#[derive(Debug, uniffi::Object)]
pub struct ProbeMonitor {
    monitored: Mutex<Monitored>,
}

impl ProbeMonitor {
    /// The state, even after a call panicked while holding it: it holds plain data, which a panic
    /// leaves as valid as any other value.
    fn monitored(&self) -> MutexGuard<'_, Monitored> {
        self.monitored.lock().unwrap_or_else(PoisonError::into_inner)
    }
}

#[uniffi::export]
impl ProbeMonitor {
    /// A probe that the driver whose key is `driver_key` decodes, monitored from now on, before its
    /// first connection. Started afresh, as after the app restarts, it judges the cook from what
    /// it receives from then on.
    ///
    /// # Errors
    ///
    /// [`BindingError::UnknownDriver`] when no registered driver has this key.
    #[uniffi::constructor]
    pub fn new(driver_key: String) -> Result<Self, BindingError> {
        let Some(driver) = DRIVERS.iter().find(|driver| driver.key() == driver_key) else {
            return Err(BindingError::UnknownDriver { key: driver_key });
        };
        Ok(Self {
            monitored: Mutex::new(Monitored {
                driver,
                session: None,
                snapshot: model::Snapshot::default(),
                link: LinkTracker::new(driver),
                progress: CookProgress::new(),
                events: CookEvents::new(),
                health: FrameHealth::new(),
                source: Source::Unsettled,
            }),
        })
    }

    /// Records that a connection opened at `at_millis`, before its connection script runs: a new
    /// session decodes it. The probe's silence on it counts from then. Nothing happens once the
    /// monitor follows a gateway's stream.
    pub fn on_connected(&self, at_millis: u64) {
        let mut monitored = self.monitored();
        if monitored.follows_frames() {
            monitored.open(Timestamp::from_millis(at_millis));
        }
    }

    /// Decodes a frame received from `characteristic` at `at_millis`, then feeds the link, the
    /// cook progress and the cook events, and returns the events it raised, in this order: probe
    /// found, target reached, cook ended, probe lost. A client hands on each one: no later call
    /// returns it again. A frame that comes with no connection recorded opens one at its time.
    /// Once the monitor follows a gateway's stream, a frame changes nothing and raises no event.
    ///
    /// # Errors
    ///
    /// [`FrameError`] when the frame is damaged: it is dropped and changes nothing but the count
    /// of [`frame_problem`](Self::frame_problem), and the timer brings the time it came at.
    #[expect(clippy::needless_pass_by_value, reason = "UniFFI hands the bytes to Rust by value")]
    pub fn on_frame(
        &self,
        characteristic: Uuid,
        value: Vec<u8>,
        at_millis: u64,
    ) -> Result<Vec<CookEvent>, FrameError> {
        let now = Timestamp::from_millis(at_millis);
        let mut guard = self.monitored();
        let monitored = &mut *guard;
        if !monitored.follows_frames() {
            return Ok(Vec::new());
        }
        let session = match &mut monitored.session {
            Some(session) => session,
            None => monitored.open(now),
        };
        let result = session.on_frame(characteristic, &value, now);
        let decoded = *session.snapshot();
        // Recorded before a rejected frame returns, so that it counts towards a frame problem.
        monitored.health.record(monitored.driver.frame_content(characteristic), &result);
        result?;
        monitored.snapshot = decoded;
        let snapshot = &monitored.snapshot;
        monitored.link.update(snapshot);
        if let Some(status) = &snapshot.cook {
            monitored.progress.update(status, now);
        }
        Ok(monitored.events.on_snapshot(snapshot, now, &monitored.link).map(Into::into).collect())
    }

    /// Records the end of the connection at `at_millis`, and says whether it was expected; `None`
    /// when no connection was open, which records nothing. The latest values remain.
    pub fn on_disconnected(&self, at_millis: u64) -> Option<Disconnection> {
        let mut monitored = self.monitored();
        let mut session = monitored.session.take()?;
        let disconnection = session.on_disconnected(Timestamp::from_millis(at_millis));
        monitored.link.on_disconnected(disconnection);
        Some(disconnection.into())
    }

    /// Takes the time `at_millis` from the client's timer, when no frame comes, and returns the
    /// events it raised: probe found, then probe lost.
    pub fn tick(&self, at_millis: u64) -> Vec<CookEvent> {
        self.monitored().tick(Timestamp::from_millis(at_millis))
    }

    /// Records that a gateway's event stream opened at `at_millis`, to follow the probe whose
    /// entities are on `device`, as the stream names it, or on the gateway's own device for
    /// `None`; from then on, the monitor follows the stream. What it knows of the probe carries on
    /// from the last stream of the same device; another device starts everything afresh, the cook,
    /// its remaining time and its events included, as a new monitor does. The link opens once the
    /// gateway reads the probe connected on the stream. Returns the events the time raised, as
    /// [`tick`](Self::tick) does. Nothing happens once the monitor follows the probe's frames.
    pub fn on_event_stream_opened(&self, device: Option<String>, at_millis: u64) -> Vec<CookEvent> {
        let mut guard = self.monitored();
        let monitored = &mut *guard;
        match &mut monitored.source {
            Source::Frames => return Vec::new(),
            Source::Stream(stream) if stream.device == device => stream.relay.on_stream_opened(),
            source => {
                // What was restored before the first stream is its probe's: only the cook of
                // another device goes.
                if matches!(source, Source::Stream(_)) {
                    monitored.progress = CookProgress::new();
                    monitored.events = CookEvents::new();
                }
                let mut relay = Relay::new();
                relay.on_stream_opened();
                *source = Source::Stream(Stream { device, relay });
            }
        }
        monitored.tick(Timestamp::from_millis(at_millis))
    }

    /// Reads an event of the open stream, of type `event` with `data`, received at `at_millis`, as
    /// `ESPHome`'s web server sends it, then feeds the cook progress and the cook events, and
    /// returns the events raised, in the order of [`on_frame`](Self::on_frame). An event of
    /// another entity or device, a keep-alive, a log line or data the monitor cannot read changes
    /// no value, and only says that the stream is alive. Nothing happens before a stream opened.
    #[expect(clippy::needless_pass_by_value, reason = "UniFFI hands the text to Rust by value")]
    pub fn on_event_stream_event(
        &self,
        event: String,
        data: String,
        at_millis: u64,
    ) -> Vec<CookEvent> {
        let now = Timestamp::from_millis(at_millis);
        let mut guard = self.monitored();
        let monitored = &mut *guard;
        let Some(stream) = monitored.source.stream_mut() else { return Vec::new() };
        let state = State::read(&event, &data);
        let Some((entity, state)) = state.as_ref().and_then(|state| {
            relay::entity_of(state.id(), stream.device.as_deref()).map(|entity| (entity, state))
        }) else {
            stream.relay.on_other_event(now);
            return monitored.tick(now);
        };
        stream.relay.on_entity(entity, state.value(), now);
        let snapshot = stream.relay.snapshot();
        if let Some(status) = &snapshot.cook {
            monitored.progress.update(status, now);
        }
        monitored
            .events
            .on_snapshot(&snapshot, now, stream.relay.link_tracker())
            .map(Into::into)
            .collect()
    }

    /// Records that the stream closed at `at_millis`: the link turns docked if the gateway last
    /// read the probe docked, lost otherwise, and the link signal unknown; the latest values
    /// remain. Returns the events the time raised, as [`tick`](Self::tick) does. Nothing happens
    /// when no stream opened.
    pub fn on_event_stream_closed(&self, at_millis: u64) -> Vec<CookEvent> {
        let mut monitored = self.monitored();
        let Some(stream) = monitored.source.stream_mut() else { return Vec::new() };
        stream.relay.on_stream_closed();
        monitored.tick(Timestamp::from_millis(at_millis))
    }

    /// The latest values, kept between connections, or between streams.
    #[must_use]
    pub fn snapshot(&self) -> Snapshot {
        let monitored = self.monitored();
        match monitored.source.stream() {
            Some(stream) => Snapshot::from(&stream.relay.snapshot()),
            None => Snapshot::from(&monitored.snapshot),
        }
    }

    /// The state of the link at `now_millis`. On a stream, it turns silent as soon as the gateway
    /// reads the probe silent, and after 30 s without any event while the gateway reads it
    /// connected.
    #[must_use]
    pub fn link_state(&self, now_millis: u64) -> LinkState {
        let now = Timestamp::from_millis(now_millis);
        let monitored = self.monitored();
        match monitored.source.stream() {
            Some(stream) => stream.relay.link_state(now).into(),
            None => monitored.link.state(now).into(),
        }
    }

    /// When the probe last brought new readings, on any connection or stream; `None` if it never
    /// has.
    #[must_use]
    pub fn last_heard_millis(&self) -> Option<u64> {
        let monitored = self.monitored();
        match monitored.source.stream() {
            Some(stream) => stream.relay.last_heard(),
            None => monitored.link.last_heard(),
        }
        .map(Timestamp::millis)
    }

    /// The signal strength of the link through which a gateway follows the probe, in dBm, as the
    /// gateway last published it on the open stream; `None` on frames, whose link the client reads
    /// itself.
    #[must_use]
    pub fn link_signal(&self) -> Option<i8> {
        self.monitored().source.stream().and_then(|stream| stream.relay.link_signal())
    }

    /// The frames of one content that the driver keeps rejecting, three in a row at least, across
    /// connections; `None` once a frame of that content is accepted. The longest run when several
    /// contents are rejected. On a stream, the problem the gateway reads, with the count that
    /// raises one, since the gateway does not publish its count.
    #[must_use]
    pub fn frame_problem(&self) -> Option<FrameProblem> {
        let monitored = self.monitored();
        match monitored.source.stream() {
            Some(stream) => stream.relay.frame_problem(),
            None => monitored.health.problem(),
        }
        .map(Into::into)
    }

    /// What to show for the remaining time at `now_millis`.
    #[must_use]
    pub fn remaining_time(&self, now_millis: u64) -> RemainingTime {
        self.monitored().progress.remaining_time(Timestamp::from_millis(now_millis)).into()
    }

    /// Whether a cook is under way, from its target being set until it is idle or ended: once
    /// ended, a target reached or resting state starts no new one.
    #[must_use]
    pub fn cook_under_way(&self) -> bool {
        self.monitored().events.cook_under_way()
    }

    /// The time to target of the cook under way, in seconds, once known: a client shows it at the
    /// target, before the cook ends.
    #[must_use]
    pub fn time_to_target_seconds(&self) -> Option<u32> {
        self.monitored().events.time_to_target_seconds()
    }

    /// The core temperature at the start of the cook under way, in degrees Celsius, once known: a
    /// client draws the cook's progress from it to the target.
    #[must_use]
    pub fn start_core_celsius(&self) -> Option<f32> {
        self.monitored().events.start_core_celsius()
    }

    /// Restores the start core of the cook a client followed before the app restarted, in degrees
    /// Celsius, before the first frame: the cook the first status reports takes it if it has
    /// already started cooking, the same cook carried on; a cook first reported set does not.
    pub fn restore_start_core_celsius(&self, celsius: f32) {
        self.monitored().events.restore_start_core_celsius(celsius);
    }
}

//! A gateway's rules: a board that monitors one probe on its own, with no person to pick it, and
//! keeps the link through a whole cook. The ESPHome component relays between the board's
//! Bluetooth stack and this module, and decides nothing itself.
//!
//! A [`Gateway`] monitors one device for one driver: the first device whose advertising packet the
//! driver claims, or only the configured address. It takes what the board reports (advertising
//! packets, connection events and frames, each with the board's time) and answers what to do next:
//! connect, run the driver's next connection step, or drop a silent connection. Between those, it
//! gives what to show: the latest values, the link state, the remaining time, the frame problem and
//! the signal strength of the probe link, and the [`Entities`] a board
//! publishes, with those that changed since it last published.
//!
//! The link is kept open: after a connection ends, for any reason, or an attempt fails, the next
//! advertising packet of the monitored device brings a new attempt. A connection that turns silent
//! ([`LinkState::Silent`]) is dropped, so that a half-open link does not hold the gateway for the
//! rest of the cook.
//!
//! The gateway reads and subscribes only, through the connection steps its driver declares, and has
//! no way to bond. It runs on the times it is given, never on a clock of its own; they come from a
//! monotonic clock (see [`Timestamp`]). It holds no heap memory, so that a board can keep it in
//! static storage.

use core::ffi::CStr;

use rotisseur_domain::cook_progress::{CookProgress, RemainingTime};
use rotisseur_domain::driver::{
    Advertisement, Driver, FrameContent, FrameError, GattOperation, Session, Uuid,
};
use rotisseur_domain::frame_problems::{FrameHealth, FrameProblem, THRESHOLD};
use rotisseur_domain::link::{LinkState, LinkTracker};
use rotisseur_domain::model::{ChannelKind, CookState, Snapshot, Timestamp};
use rotisseur_domain::signal::measured_rssi;

use crate::{AnyDriver, AnySession, claimant};

/// A Bluetooth device address, as the board's stack gives it: its 48 bits in the low bits of a
/// `u64`, the first byte of the address the most significant. Compared as a number, so that no
/// spelling of it can make one device two.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct DeviceAddress(u64);

impl DeviceAddress {
    /// The address whose 48 bits are the low bits of `bits`; the high 16 bits are ignored.
    #[must_use]
    pub const fn new(bits: u64) -> Self {
        Self(bits & 0xFFFF_FFFF_FFFF)
    }

    /// The address's 48 bits, in the low bits.
    #[must_use]
    pub const fn bits(self) -> u64 {
        self.0
    }
}

/// How often the board reads the signal strength of an open connection, in milliseconds: as often
/// as the app reads its own.
pub const SIGNAL_INTERVAL_MILLIS: u64 = 5_000;

/// What the board does next with its Bluetooth stack.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Action {
    /// Nothing.
    None,
    /// Open a connection to the device at this address, then report how the attempt ended with
    /// [`Gateway::on_connected`] or [`Gateway::on_connect_failed`].
    Connect(DeviceAddress),
    /// Close the open connection, then report its end with [`Gateway::on_disconnected`].
    Drop,
}

/// Where the gateway stands with its device's connection.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Connection {
    /// No connection, nor attempt: the device's next advertising packet brings one.
    Closed,
    /// An attempt is under way.
    Connecting,
    /// A connection is open; `next_step` is the index of the connection step to run next.
    Open { next_step: usize },
    /// The gateway asked to drop the open connection, and waits for its end.
    Dropping,
}

/// One gateway's rules, for one driver and one device.
#[derive(Debug, Clone)]
pub struct Gateway {
    /// The driver whose devices this gateway monitors.
    driver: AnyDriver,
    /// The only address to monitor, when the configuration names one.
    configured: Option<DeviceAddress>,
    /// The device monitored, once one has been claimed.
    monitored: Option<DeviceAddress>,
    /// Where the connection stands.
    connection: Connection,
    /// The session of the open connection, or of the last one.
    session: AnySession,
    /// The latest values: the session's, as of its latest frame, laid over `kept`. A value remains
    /// between connections until the next session reports its own, and the link state tells it is
    /// not fresh.
    shown: Snapshot,
    /// The values shown when the open connection, or the last one, opened.
    kept: Snapshot,
    /// The link, across connections.
    link: LinkTracker,
    /// The cook's remaining time, across connections.
    progress: CookProgress,
    /// The frames rejected in a row, across connections.
    health: FrameHealth,
    /// The signal strength at which the board hears the device it connects to, over the open
    /// connection, in dBm; `None` without a connection or a measure.
    link_signal: Option<i8>,
    /// When the board was last asked to read the signal strength, over the open connection.
    signal_read: Option<Timestamp>,
    /// What the board last published.
    publisher: Publisher,
}

impl Gateway {
    /// A gateway that monitors a device of `driver`: the one at `configured` only, when given, or
    /// else the first one whose advertising packet `driver` claims.
    #[must_use]
    pub fn new(driver: AnyDriver, configured: Option<DeviceAddress>) -> Self {
        Self {
            driver,
            configured,
            monitored: None,
            connection: Connection::Closed,
            session: driver.open_session(),
            shown: Snapshot::default(),
            kept: Snapshot::default(),
            link: LinkTracker::new(&driver),
            progress: CookProgress::new(),
            health: FrameHealth::new(),
            link_signal: None,
            signal_read: None,
            publisher: Publisher::new(),
        }
    }

    /// The driver whose devices this gateway monitors.
    #[must_use]
    pub const fn driver(&self) -> AnyDriver {
        self.driver
    }

    /// The device monitored, once one has been claimed.
    #[must_use]
    pub const fn monitored(&self) -> Option<DeviceAddress> {
        self.monitored
    }

    /// Takes an advertising packet received from `address`: the advertising packet alone, never
    /// merged with a scan response, so that the gateway behaves the same next to a Bluetooth proxy
    /// that scans passively. Answers [`Action::Connect`] when the packet comes from the monitored
    /// device, or from the first device the driver claims at the configured address if any, and no
    /// connection is open or under way.
    pub fn on_advertisement(
        &mut self,
        address: DeviceAddress,
        advertisement: &Advertisement<'_>,
    ) -> Action {
        if self.connection != Connection::Closed {
            return Action::None;
        }
        let wanted = self.monitored.or(self.configured).is_none_or(|wanted| wanted == address);
        if !wanted || !self.claims(advertisement) {
            return Action::None;
        }
        self.monitored = Some(address);
        self.connection = Connection::Connecting;
        Action::Connect(address)
    }

    /// Records that the connection asked for opened at `at`, and opens a session for it. The board
    /// then runs the connection steps that [`next_step`](Self::next_step) gives.
    pub fn on_connected(&mut self, at: Timestamp) {
        if self.connection != Connection::Connecting {
            return;
        }
        self.session = self.driver.open_session();
        self.kept = self.shown;
        self.link.on_connected(at);
        self.link_signal = None;
        self.signal_read = None;
        self.connection = Connection::Open { next_step: 0 };
    }

    /// Records that the connection attempt failed, as when the charger already serves all the
    /// clients it can. The link state does not change, and the device's next advertising packet
    /// brings a new attempt.
    pub fn on_connect_failed(&mut self) {
        if self.connection == Connection::Connecting {
            self.connection = Connection::Closed;
        }
    }

    /// The next connection step to run on the open connection: a read or a subscription, in the
    /// order the driver declares, each given once. The board asks again once a step has ended, and
    /// goes on after a step that failed: a connection that brings no readings turns silent and is
    /// dropped. `None` when every step has been given, or no connection is open.
    pub fn next_step(&mut self) -> Option<GattOperation> {
        let Connection::Open { next_step } = self.connection else { return None };
        let step = self.driver.connection_script().get(next_step).copied()?;
        self.connection = Connection::Open { next_step: next_step + 1 };
        Some(step)
    }

    /// Takes a frame read or notified on the open connection from `characteristic`, received at
    /// `at`. A frame outside an open connection is ignored, and counts for no frame problem.
    ///
    /// # Errors
    ///
    /// [`FrameError`] when the frame is damaged. It is dropped, and the previous values remain;
    /// it counts towards a frame problem ([`frame_problem`](Self::frame_problem)).
    pub fn on_frame(
        &mut self,
        characteristic: Uuid,
        value: &[u8],
        at: Timestamp,
    ) -> Result<(), FrameError> {
        if !matches!(self.connection, Connection::Open { .. } | Connection::Dropping) {
            return Ok(());
        }
        let result = self.session.on_frame(characteristic, value, at);
        self.health.record(self.driver.frame_content(characteristic), &result);
        let fresh = self.session.snapshot();
        self.shown = self.kept.laid_over(fresh);
        self.link.update(fresh);
        if result.is_ok()
            && let Some(status) = fresh.cook
        {
            self.progress.update(&status, at);
        }
        result
    }

    /// Records that the connection ended at `at`, whoever closed it, or that an attempt under way
    /// ended without opening. The device's next advertising packet brings a new attempt.
    pub fn on_disconnected(&mut self, at: Timestamp) {
        match self.connection {
            Connection::Open { .. } | Connection::Dropping => {
                let disconnection = self.session.on_disconnected(at);
                self.shown = self.kept.laid_over(self.session.snapshot());
                self.link.on_disconnected(disconnection);
            }
            Connection::Connecting | Connection::Closed => {}
        }
        self.link_signal = None;
        self.connection = Connection::Closed;
    }

    /// Whether the board reads the signal strength of the open connection at `now`: once the
    /// connection has opened, then every [`SIGNAL_INTERVAL_MILLIS`]. The board passes the reading
    /// to [`on_signal`](Self::on_signal).
    pub fn signal_due(&mut self, now: Timestamp) -> bool {
        if !matches!(self.connection, Connection::Open { .. }) {
            return false;
        }
        let due =
            self.signal_read.is_none_or(|read| now.millis_since(read) >= SIGNAL_INTERVAL_MILLIS);
        if due {
            self.signal_read = Some(now);
        }
        due
    }

    /// Takes the signal strength at which the board hears the device it connects to, over the open
    /// connection, in dBm as its Bluetooth stack reported it: 127, "not available", reads unknown. A reading
    /// outside an open connection is ignored.
    pub fn on_signal(&mut self, reported_dbm: i32) {
        if matches!(self.connection, Connection::Open { .. } | Connection::Dropping) {
            self.link_signal = measured_rssi(reported_dbm);
        }
    }

    /// The signal strength at which the board hears the device it connects to, over the open
    /// connection, in dBm; `None` without a connection or a measure.
    #[must_use]
    pub const fn link_signal(&self) -> Option<i8> {
        self.link_signal
    }

    /// What to do at `now`, asked by the board regularly: [`Action::Drop`] once, when the open
    /// connection has turned silent.
    pub fn poll(&mut self, now: Timestamp) -> Action {
        match (self.connection, self.link.state(now)) {
            (Connection::Open { .. }, LinkState::Silent { .. }) => {
                self.connection = Connection::Dropping;
                Action::Drop
            }
            _ => Action::None,
        }
    }

    /// The latest values: those of the open connection, and for each value it has not reported
    /// yet, the one before. Empty before the first frame.
    #[must_use]
    pub const fn snapshot(&self) -> &Snapshot {
        &self.shown
    }

    /// The link state at `now`.
    #[must_use]
    pub fn link_state(&self, now: Timestamp) -> LinkState {
        self.link.state(now)
    }

    /// The remaining time to show at `now`.
    #[must_use]
    pub fn remaining_time(&self, now: Timestamp) -> RemainingTime {
        self.progress.remaining_time(now)
    }

    /// The content whose frames the driver keeps rejecting, if any, across connections.
    #[must_use]
    pub fn frame_problem(&self) -> Option<FrameProblem> {
        self.health.problem()
    }

    /// The entities' values at `now`.
    #[must_use]
    pub fn entities(&self, now: Timestamp) -> Entities {
        Entities::new(&self.shown, self.remaining_time(now), self.link_state(now))
            .with_frame_problem(self.frame_problem())
            .with_link_signal(self.link_signal)
            .with_driver(Some(self.driver.key()))
    }

    /// The entities' values at `now`, to publish, with those that changed since the last call
    /// (see [`Publisher`]).
    pub fn publish(&mut self, now: Timestamp) -> (Entities, Changed) {
        let entities = self.entities(now);
        (entities, self.publisher.publish(&entities))
    }

    /// Whether the gateway's driver alone claims `advertisement`.
    fn claims(&self, advertisement: &Advertisement<'_>) -> bool {
        claimant(advertisement).is_some_and(|driver| driver.key() == self.driver.key())
    }
}

/// One entity a gateway publishes for its probe.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum Entity {
    /// Core temperature, in degrees Celsius.
    CoreTemperature,
    /// Ambient temperature measured by the probe, in degrees Celsius: never the oven's.
    AmbientTemperature,
    /// Target core temperature, in degrees Celsius.
    TargetTemperature,
    /// Remaining time, in whole minutes.
    RemainingTime,
    /// Cook state, one of the names [`cook_state_name`] gives.
    CookState,
    /// Link state, one of the names [`link_state_name`] gives.
    LinkState,
    /// Incomplete data: the frame problem's code and content, as [`incomplete_data_name`] gives
    /// them, or `none`. A diagnostic entity.
    IncompleteData,
    /// The probe's estimate of the remaining time, in seconds, as the driver decoded it: neither
    /// smoothed nor rounded. A diagnostic entity, so that a client rebuilds the cook progress from
    /// the probe's own input.
    Estimate,
    /// Time since the cook entered the cooking state, in seconds, as the driver decoded it.
    ElapsedCookingTime,
    /// The probe's battery level, in percent. A diagnostic entity.
    Battery,
    /// The probe's signal strength as the charger hears it, in dBm. A diagnostic entity.
    ProbeSignal,
    /// The signal strength of the probe link: how the gateway hears the device it connects to, the
    /// charger for the Thermomix Sensor, in dBm. A diagnostic entity.
    LinkSignal,
    /// The key of the driver that follows the probe, such as `thermomix-sensor`: a client reads by
    /// it which probe the entities describe. A diagnostic entity, published once.
    Driver,
}

impl Entity {
    /// Every entity.
    pub const ALL: [Self; 13] = [
        Self::CoreTemperature,
        Self::AmbientTemperature,
        Self::TargetTemperature,
        Self::RemainingTime,
        Self::CookState,
        Self::LinkState,
        Self::IncompleteData,
        Self::Estimate,
        Self::ElapsedCookingTime,
        Self::Battery,
        Self::ProbeSignal,
        Self::LinkSignal,
        Self::Driver,
    ];

    /// The entity's bit in [`Changed::bits`].
    #[must_use]
    pub const fn bit(self) -> u16 {
        1 << match self {
            Self::CoreTemperature => 0,
            Self::AmbientTemperature => 1,
            Self::TargetTemperature => 2,
            Self::RemainingTime => 3,
            Self::CookState => 4,
            Self::LinkState => 5,
            Self::IncompleteData => 6,
            Self::Estimate => 7,
            Self::ElapsedCookingTime => 8,
            Self::Battery => 9,
            Self::ProbeSignal => 10,
            Self::Driver => 11,
            Self::LinkSignal => 12,
        }
    }

    /// The entity's standard name, the one the package, the example and the README give it, and
    /// the one a client reads the gateway's entities by.
    #[must_use]
    pub const fn name(self) -> &'static str {
        match self {
            Self::CoreTemperature => "Core temperature",
            Self::AmbientTemperature => "Ambient temperature",
            Self::TargetTemperature => "Target temperature",
            Self::RemainingTime => "Remaining time",
            Self::CookState => "Cook state",
            Self::LinkState => "Link state",
            Self::IncompleteData => "Incomplete data",
            Self::Estimate => "Estimate",
            Self::ElapsedCookingTime => "Elapsed cooking time",
            Self::Battery => "Probe battery",
            Self::ProbeSignal => "Probe signal",
            Self::LinkSignal => "Link signal",
            Self::Driver => "Driver",
        }
    }

    /// The entity whose standard name is `name`, exactly.
    #[must_use]
    pub fn from_name(name: &str) -> Option<Self> {
        Self::ALL.into_iter().find(|entity| entity.name() == name)
    }

    /// Whether the entity's value is a text, published as a text sensor; the others are numbers,
    /// published as sensors.
    #[must_use]
    pub const fn is_text(self) -> bool {
        matches!(self, Self::CookState | Self::LinkState | Self::IncompleteData | Self::Driver)
    }
}

/// The entities whose value changed since the last publication.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub struct Changed(u16);

impl Changed {
    /// Whether `entity` changed.
    #[must_use]
    pub const fn contains(self, entity: Entity) -> bool {
        self.0 & entity.bit() != 0
    }

    /// Whether no entity changed.
    #[must_use]
    pub const fn is_empty(self) -> bool {
        self.0 == 0
    }

    /// One bit per changed entity, [`Entity::bit`].
    #[must_use]
    pub const fn bits(self) -> u16 {
        self.0
    }

    const fn with(self, entity: Entity) -> Self {
        Self(self.0 | entity.bit())
    }

    const fn with_if(self, entity: Entity, changed: bool) -> Self {
        if changed { self.with(entity) } else { self }
    }
}

/// The values a gateway publishes for its probe. `None` reads unknown, never zero.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Entities {
    /// Core temperature, in degrees Celsius.
    pub core_celsius: Option<f32>,
    /// Ambient temperature measured by the probe, in degrees Celsius.
    pub ambient_celsius: Option<f32>,
    /// Target core temperature, in degrees Celsius: unknown while no cook is set.
    pub target_celsius: Option<f32>,
    /// Remaining time in whole minutes, rounded up, as the app shows it: zero once the target is
    /// reached, unknown while no cook is under way or the probe has no estimate yet.
    pub remaining_minutes: Option<u32>,
    /// Cook state, unknown until the probe reports one.
    pub cook_state: Option<CookState>,
    /// Link state.
    pub link_state: LinkState,
    /// The frame problem, `None` without one. Its count is not published: the entity changes
    /// when the problem appears, changes code or content, or clears.
    pub frame_problem: Option<FrameProblem>,
    /// The probe's estimate of the remaining time, in seconds, as the driver decoded it: unknown
    /// while the probe has none.
    pub estimate_seconds: Option<u32>,
    /// Time since the cook entered the cooking state, in seconds, as the driver decoded it:
    /// unknown while the probe gives none.
    pub elapsed_cooking_seconds: Option<u32>,
    /// The probe's battery level, in percent, unknown until the probe reports one.
    pub battery_percent: Option<u8>,
    /// The probe's signal strength as the charger hears it, in dBm, unknown until the probe
    /// reports one.
    pub signal_dbm: Option<i8>,
    /// The signal strength of the probe link, in dBm: unknown without a connection or a measure
    /// ([`with_link_signal`](Self::with_link_signal)).
    pub link_signal_dbm: Option<i8>,
    /// The key of the driver that follows the probe, unknown until given
    /// ([`with_driver`](Self::with_driver)).
    pub driver: Option<&'static str>,
}

impl Entities {
    /// The entities that show `snapshot`, with `remaining` and `link`, no frame problem, no
    /// link signal and no driver.
    #[must_use]
    pub fn new(snapshot: &Snapshot, remaining: RemainingTime, link: LinkState) -> Self {
        let celsius = |kind| snapshot.channels.get(kind).map(|channel| channel.celsius);
        Self {
            core_celsius: celsius(ChannelKind::Core),
            ambient_celsius: celsius(ChannelKind::Ambient),
            target_celsius: snapshot.cook.and_then(|cook| cook.target_celsius),
            remaining_minutes: remaining_minutes(remaining),
            cook_state: snapshot.cook.map(|cook| cook.state),
            link_state: link,
            frame_problem: None,
            estimate_seconds: snapshot.cook.and_then(|cook| cook.remaining_seconds),
            elapsed_cooking_seconds: snapshot.cook.and_then(|cook| cook.elapsed_cooking_seconds),
            battery_percent: snapshot.battery_percent,
            signal_dbm: snapshot.signal_dbm,
            link_signal_dbm: None,
            driver: None,
        }
    }

    /// The same entities, with `problem` as the frame problem.
    #[must_use]
    pub const fn with_frame_problem(self, problem: Option<FrameProblem>) -> Self {
        Self { frame_problem: problem, ..self }
    }

    /// The same entities, with `dbm` as the signal strength of the probe link.
    #[must_use]
    pub const fn with_link_signal(self, dbm: Option<i8>) -> Self {
        Self { link_signal_dbm: dbm, ..self }
    }

    /// The same entities, with `driver` as the key of the driver that follows the probe.
    #[must_use]
    pub const fn with_driver(self, driver: Option<&'static str>) -> Self {
        Self { driver, ..self }
    }

    /// Every entity unknown, the link waiting, no frame problem, no driver: what Home Assistant
    /// shows before any publication.
    const UNKNOWN: Self = Self {
        core_celsius: None,
        ambient_celsius: None,
        target_celsius: None,
        remaining_minutes: None,
        cook_state: None,
        link_state: LinkState::Waiting,
        frame_problem: None,
        estimate_seconds: None,
        elapsed_cooking_seconds: None,
        battery_percent: None,
        signal_dbm: None,
        link_signal_dbm: None,
        driver: None,
    };

    /// The entities whose published value differs from `earlier`'s. A cook state or a driver that
    /// turns unknown is not published: a text has no unknown value.
    pub fn changed_since(&self, earlier: &Self) -> Changed {
        let bits = |celsius: Option<f32>| celsius.map(f32::to_bits);
        let cook_state = self.cook_state.map(cook_state_name);
        Changed::default()
            .with_if(Entity::CoreTemperature, bits(self.core_celsius) != bits(earlier.core_celsius))
            .with_if(
                Entity::AmbientTemperature,
                bits(self.ambient_celsius) != bits(earlier.ambient_celsius),
            )
            .with_if(
                Entity::TargetTemperature,
                bits(self.target_celsius) != bits(earlier.target_celsius),
            )
            .with_if(Entity::RemainingTime, self.remaining_minutes != earlier.remaining_minutes)
            .with_if(Entity::CookState, cook_state != earlier.cook_state.map(cook_state_name))
            .with_if(
                Entity::LinkState,
                link_state_name(self.link_state) != link_state_name(earlier.link_state),
            )
            .with_if(
                Entity::IncompleteData,
                incomplete_data_name(self.frame_problem)
                    != incomplete_data_name(earlier.frame_problem),
            )
            .with_if(Entity::Estimate, self.estimate_seconds != earlier.estimate_seconds)
            .with_if(
                Entity::ElapsedCookingTime,
                self.elapsed_cooking_seconds != earlier.elapsed_cooking_seconds,
            )
            .with_if(Entity::Battery, self.battery_percent != earlier.battery_percent)
            .with_if(Entity::ProbeSignal, self.signal_dbm != earlier.signal_dbm)
            .with_if(Entity::LinkSignal, self.link_signal_dbm != earlier.link_signal_dbm)
            .with_if(Entity::Driver, self.driver.is_some() && self.driver != earlier.driver)
    }
}

/// Tells which entities to publish: those whose value changed since the last publication. The
/// board publishes those alone, so that a cook does not write the same values to Home
/// Assistant's history again and again.
#[derive(Debug, Clone, Copy, PartialEq, Default)]
pub struct Publisher {
    /// The entities as last published, `None` before the first publication.
    published: Option<Entities>,
}

impl Publisher {
    /// Nothing published yet.
    #[must_use]
    pub const fn new() -> Self {
        Self { published: None }
    }

    /// Publishes `entities`: the ones that changed since the last call, or on the first call
    /// every entity with a value, the link state and incomplete data, so that Home Assistant
    /// reads them from the start.
    pub fn publish(&mut self, entities: &Entities) -> Changed {
        let changed = match self.published {
            Some(published) => entities.changed_since(&published),
            None => entities
                .changed_since(&Entities::UNKNOWN)
                .with(Entity::LinkState)
                .with(Entity::IncompleteData),
        };
        self.published = Some(*entities);
        changed
    }
}

/// Remaining time in whole minutes, as the app shows it: a precise countdown rounded up, the
/// approximate minutes, zero once done, and unknown otherwise.
const fn remaining_minutes(remaining: RemainingTime) -> Option<u32> {
    match remaining {
        RemainingTime::Precise { remaining_seconds, .. } => Some(remaining_seconds.div_ceil(60)),
        RemainingTime::Approximate { minutes } => Some(minutes),
        RemainingTime::Done => Some(0),
        RemainingTime::Inactive | RemainingTime::Estimating { .. } => None,
    }
}

/// The cook state's name as the cook state entity reads it.
#[must_use]
pub const fn cook_state_name(state: CookState) -> &'static CStr {
    match state {
        CookState::Idle => c"idle",
        CookState::TargetSet => c"target_set",
        CookState::Cooking => c"cooking",
        CookState::TargetReached => c"target_reached",
        CookState::Resting => c"resting",
        CookState::Ended => c"ended",
        CookState::Unknown { .. } => c"unrecognized",
    }
}

/// The cook state that `name` gives, the reverse of [`cook_state_name`]; `None` for a name it
/// never gives. The gateway does not publish the raw value of a state no driver mapping knows, so
/// `unrecognized` reads back with [`UNPUBLISHED_RAW`], a value no probe sends.
#[must_use]
pub fn cook_state_from_name(name: &str) -> Option<CookState> {
    Some(match name {
        "idle" => CookState::Idle,
        "target_set" => CookState::TargetSet,
        "cooking" => CookState::Cooking,
        "target_reached" => CookState::TargetReached,
        "resting" => CookState::Resting,
        "ended" => CookState::Ended,
        "unrecognized" => CookState::Unknown { raw: UNPUBLISHED_RAW },
        _ => return None,
    })
}

/// The raw value of an unrecognized cook state read back from its name, which leaves it out.
pub const UNPUBLISHED_RAW: u32 = u32::MAX;

/// The link state's name as the link state entity reads it.
#[must_use]
pub const fn link_state_name(state: LinkState) -> &'static CStr {
    match state {
        LinkState::Waiting => c"waiting",
        LinkState::Connected => c"connected",
        LinkState::Silent { .. } => c"silent",
        LinkState::Lost => c"lost",
        LinkState::Docked => c"docked",
        // No platform of the gateway follows a probe with a login yet (stage 5).
        LinkState::LoginRefused => c"login_refused",
    }
}

/// The link state that `name` gives, the reverse of [`link_state_name`]; `None` for a name it
/// never gives. The name leaves out when a silent link was last heard: the caller gives it as
/// `silent_since`.
#[must_use]
pub fn link_state_from_name(name: &str, silent_since: Timestamp) -> Option<LinkState> {
    Some(match name {
        "waiting" => LinkState::Waiting,
        "connected" => LinkState::Connected,
        "silent" => LinkState::Silent { since: silent_since },
        "lost" => LinkState::Lost,
        "docked" => LinkState::Docked,
        "login_refused" => LinkState::LoginRefused,
        _ => return None,
    })
}

/// The frame problem's code and content as the incomplete data entity reads them, `F1 · status`,
/// the same in every language; `none` without a problem. The count is left out, so that the
/// entity does not change with every rejected frame.
#[must_use]
pub const fn incomplete_data_name(problem: Option<FrameProblem>) -> &'static CStr {
    let Some(FrameProblem { content, error, .. }) = problem else { return c"none" };
    match (error, content) {
        (FrameError::WrongLength { .. }, FrameContent::Temperatures) => c"F1 · temperatures",
        (FrameError::WrongLength { .. }, FrameContent::CookStatus) => c"F1 · status",
        (FrameError::WrongLength { .. }, FrameContent::CookSetup) => c"F1 · setup",
        (FrameError::WrongLength { .. }, FrameContent::Battery) => c"F1 · battery",
        (FrameError::BadChecksum, FrameContent::Temperatures) => c"F2 · temperatures",
        (FrameError::BadChecksum, FrameContent::CookStatus) => c"F2 · status",
        (FrameError::BadChecksum, FrameContent::CookSetup) => c"F2 · setup",
        (FrameError::BadChecksum, FrameContent::Battery) => c"F2 · battery",
    }
}

/// The frame problem that `name` gives, the reverse of [`incomplete_data_name`]: `None` for
/// `none` and for a name it never gives. The name leaves out the count and the lengths: the
/// problem reads back with [`frame_problems::THRESHOLD`] rejections in a row, the count that
/// raises one, and a wrong length of zero expected and zero received.
///
/// [`frame_problems::THRESHOLD`]: rotisseur_domain::frame_problems::THRESHOLD
#[must_use]
pub fn incomplete_data_from_name(name: &str) -> Option<FrameProblem> {
    let (code, content) = name.split_once(" · ")?;
    let error = match code {
        "F1" => FrameError::WrongLength { expected: 0, actual: 0 },
        "F2" => FrameError::BadChecksum,
        _ => return None,
    };
    let content = match content {
        "temperatures" => FrameContent::Temperatures,
        "status" => FrameContent::CookStatus,
        "setup" => FrameContent::CookSetup,
        "battery" => FrameContent::Battery,
        _ => return None,
    };
    Some(FrameProblem { content, error, rejected_in_a_row: THRESHOLD })
}

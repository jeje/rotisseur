//! A probe followed through a gateway's event stream instead of its own frames: the relay holds the
//! latest value of each entity that the gateway publishes for one probe, rebuilds the probe's
//! snapshot from them, and follows the link from the gateway's link state and from the stream, so
//! that the cook progress and the cook events run on it as they do on frames.
//!
//! The relay takes typed inputs, an [`Entity`] and its [`Value`]; reading an event's text, such as
//! the JSON of `ESPHome`'s web server, is the client's part. [`entity_of`] says which entity an
//! event's id names for one probe, [`probe_of`] which probe a Driver event lists, and [`device_of`]
//! what an event tells of the device it names, the ones a client cannot follow among them.

use rotisseur_domain::driver::{Disconnection, Driver};
use rotisseur_domain::frame_problems::FrameProblem;
use rotisseur_domain::link::{LinkState, LinkTracker};
use rotisseur_domain::model::{
    Channel, ChannelKind, Channels, CookState, CookStatus, Snapshot, Timestamp,
};

use crate::gateway::{
    Entity, cook_state_from_name, incomplete_data_from_name, link_state_from_name,
};
use crate::{AnyDriver, DRIVERS};

/// How long the probe may go unheard on an open stream before the link turns silent: three missed
/// keep-alives of `ESPHome`'s web server, which sends one every 10 s, so that a stream that stops
/// bringing anything is noticed before the network gives up on it.
pub const SILENT_AFTER_MILLIS: u64 = 30_000;

/// The value an entity's event carries, as the client read it.
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Value<'a> {
    /// A number, as a sensor publishes it.
    Number(f64),
    /// A text, as a text sensor publishes it, or as a sensor reads a value it does not have.
    Text(&'a str),
    /// No value: a null, or anything the client could not read.
    Unknown,
}

/// The entity that an event's `id` names on one probe's device, `device`, or on the gateway's own
/// device for `None`: `{domain}/{name}` on the gateway's own device, `{domain}/{device}/{name}` on
/// a device, under the entity's standard name and in the domain it belongs to. `None` for any other
/// entity, device or domain.
#[must_use]
pub fn entity_of(id: &str, device: Option<&str>) -> Option<Entity> {
    let (on_device, entity) = standard_entity(id)?;
    (on_device == device).then_some(entity)
}

/// A probe that a gateway follows, as a Driver event lists it.
#[derive(Debug, Clone, Copy)]
pub struct GatewayProbe<'a> {
    /// The `ESPHome` device that carries the probe's entities, `None` for the gateway's own.
    pub device: Option<&'a str>,
    /// The driver whose rules the gateway applies to the probe.
    pub driver: &'static AnyDriver,
}

/// The probe that an event lists, if it is a Driver event whose key names a driver of the core:
/// the device it names and that driver. `None` for any other event, and for a key that no driver
/// has.
#[must_use]
pub fn probe_of<'a>(id: &'a str, value: Value<'a>) -> Option<GatewayProbe<'a>> {
    let GatewayDevice { device, sign } = device_of(id, value)?;
    match sign {
        ProbeSign::Driver(driver) => Some(GatewayProbe { device, driver }),
        ProbeSign::UnknownDriver(_) | ProbeSign::StandardEntity => None,
    }
}

/// A device that carries a probe's entities, as one event tells it.
#[derive(Debug, Clone, Copy)]
pub struct GatewayDevice<'a> {
    /// The `ESPHome` device that the event names, `None` for the gateway's own.
    pub device: Option<&'a str>,
    /// What the event tells of the probe the device carries.
    pub sign: ProbeSign<'a>,
}

/// What one event tells of the probe that a device carries. A client can follow the probe of a
/// device that gave a [`Driver`](Self::Driver), and none of the others: a device that gave an
/// [`UnknownDriver`](Self::UnknownDriver), or once the gateway has sent every state, nothing but
/// [`StandardEntity`](Self::StandardEntity).
#[derive(Debug, Clone, Copy)]
pub enum ProbeSign<'a> {
    /// A driver entity, whose key names this driver of the core.
    Driver(&'static AnyDriver),
    /// A driver entity, whose key no driver of the core has.
    UnknownDriver(&'a str),
    /// Another of a probe's standard entities, or a driver entity without a value: the device
    /// carries a probe, whose driver this event does not give.
    StandardEntity,
}

/// The device that an event names and what it tells of its probe, if the event is of one of a
/// probe's standard entities. `None` for any other event.
#[must_use]
pub fn device_of<'a>(id: &'a str, value: Value<'a>) -> Option<GatewayDevice<'a>> {
    let (device, entity) = standard_entity(id)?;
    let key = if entity == Entity::Driver { text(value) } else { None };
    let sign = key.map_or(ProbeSign::StandardEntity, |key| {
        DRIVERS
            .iter()
            .find(|driver| driver.key() == key)
            .map_or(ProbeSign::UnknownDriver(key), ProbeSign::Driver)
    });
    Some(GatewayDevice { device, sign })
}

/// The device that an entity's id names and the standard entity it is, `None` unless it bears a
/// standard name in the domain the entity belongs to.
fn standard_entity(id: &str) -> Option<(Option<&str>, Entity)> {
    let (domain, device, name) = split_id(id)?;
    let entity = Entity::from_name(name)?;
    let expected = if entity.is_text() { "text_sensor" } else { "sensor" };
    (domain == expected).then_some((device, entity))
}

/// An entity's id split into its domain, its device if it names one, and its name.
fn split_id(id: &str) -> Option<(&str, Option<&str>, &str)> {
    let (domain, rest) = id.split_once('/')?;
    Some(match rest.rsplit_once('/') {
        Some((device, name)) => (domain, Some(device), name),
        None => (domain, None, rest),
    })
}

/// One probe followed through a gateway's event stream. A client keeps one relay per probe across
/// streams, and tells it when each stream opens and closes.
#[derive(Debug, Clone)]
pub struct Relay {
    /// The latest core temperature, in °C.
    core_celsius: Option<f32>,
    /// The latest ambient temperature, in °C.
    ambient_celsius: Option<f32>,
    /// The latest target temperature, in °C.
    target_celsius: Option<f32>,
    /// The latest cook state.
    cook_state: Option<CookState>,
    /// The latest estimate of the time left, in seconds.
    estimate_seconds: Option<u32>,
    /// The latest elapsed cooking time, in seconds.
    elapsed_cooking_seconds: Option<u32>,
    /// The latest battery level, in percent.
    battery_percent: Option<u8>,
    /// The latest signal strength of the probe, in dBm.
    probe_signal_dbm: Option<i8>,
    /// The latest signal strength of the link through which the gateway follows the probe, in dBm.
    link_signal_dbm: Option<i8>,
    /// The latest frame problem.
    frame_problem: Option<FrameProblem>,
    /// The gateway's latest link state on the open stream, `None` before it reads one.
    gateway_link: Option<LinkState>,
    /// Whether a stream is open.
    stream_open: bool,
    /// When the tracker's connection opened, while it is open.
    opened: Option<Timestamp>,
    /// Whether the tracker has ever had a connection.
    ever_opened: bool,
    /// The link, heard at each event while the gateway reads connected.
    link: LinkTracker,
}

impl Default for Relay {
    fn default() -> Self {
        Self::new()
    }
}

impl Relay {
    /// A relay that has received nothing, its link waiting.
    #[must_use]
    pub const fn new() -> Self {
        Self {
            core_celsius: None,
            ambient_celsius: None,
            target_celsius: None,
            cook_state: None,
            estimate_seconds: None,
            elapsed_cooking_seconds: None,
            battery_percent: None,
            probe_signal_dbm: None,
            link_signal_dbm: None,
            frame_problem: None,
            gateway_link: None,
            stream_open: false,
            opened: None,
            ever_opened: false,
            link: LinkTracker::with_silent_after(SILENT_AFTER_MILLIS),
        }
    }

    /// A stream opened. The link opens only once the gateway reads connected, silent or docked on
    /// it.
    pub const fn on_stream_opened(&mut self) {
        self.stream_open = true;
        self.gateway_link = None;
    }

    /// An event of the probe's `entity` arrived at `at`, carrying `value`.
    pub fn on_entity(&mut self, entity: Entity, value: Value<'_>, at: Timestamp) {
        match entity {
            Entity::CoreTemperature => self.core_celsius = celsius(value),
            Entity::AmbientTemperature => self.ambient_celsius = celsius(value),
            Entity::TargetTemperature => self.target_celsius = celsius(value),
            Entity::CookState => self.cook_state = text(value).and_then(cook_state_from_name),
            Entity::LinkState => {
                self.gateway_link = text(value).and_then(|name| link_state_from_name(name, at));
                self.follow_gateway(at);
            }
            Entity::IncompleteData => {
                self.frame_problem = text(value).and_then(incomplete_data_from_name);
            }
            Entity::Estimate => self.estimate_seconds = seconds(value),
            Entity::ElapsedCookingTime => self.elapsed_cooking_seconds = seconds(value),
            Entity::Battery => self.battery_percent = percent(value),
            Entity::ProbeSignal => self.probe_signal_dbm = dbm(value),
            Entity::LinkSignal => self.link_signal_dbm = dbm(value),
            // The remaining time is the gateway's own reading of the cook, which the client
            // reads again from the cook; the driver lists the probe, and is read by `probe_of`.
            Entity::RemainingTime | Entity::Driver => {}
        }
        self.on_event(at);
    }

    /// Any other event of the stream arrived at `at`: another entity's, another device's, a
    /// keep-alive or a log line. It changes no value, but the probe counts as heard if the gateway
    /// reads connected.
    pub fn on_other_event(&mut self, at: Timestamp) {
        self.on_event(at);
    }

    /// The stream closed. The link turns docked if the gateway last read docked, lost otherwise,
    /// and stays waiting if the gateway never read a connection; the link signal turns unknown.
    pub const fn on_stream_closed(&mut self) {
        if self.opened.is_some() {
            let ended = if matches!(self.gateway_link, Some(LinkState::Docked)) {
                Disconnection::ProbeDocked
            } else {
                Disconnection::Lost
            };
            self.close_connection(ended);
        }
        self.stream_open = false;
        self.gateway_link = None;
        self.link_signal_dbm = None;
    }

    /// The probe's snapshot, rebuilt from the latest value of each entity. Its channels are
    /// measured by the probe and stamped with the time the probe was last heard, the clock's
    /// origin if it never was.
    #[must_use]
    pub fn snapshot(&self) -> Snapshot {
        let received_at = self.link.last_heard().unwrap_or(Timestamp::from_millis(0));
        let mut channels = Channels::default();
        for (kind, celsius) in
            [(ChannelKind::Core, self.core_celsius), (ChannelKind::Ambient, self.ambient_celsius)]
        {
            if let Some(celsius) = celsius {
                channels.set(Channel { kind, celsius, measured_by_probe: true, received_at });
            }
        }
        Snapshot {
            channels,
            cook: self.cook_state.map(|state| CookStatus {
                state,
                target_celsius: self.target_celsius,
                remaining_seconds: self.estimate_seconds,
                elapsed_cooking_seconds: self.elapsed_cooking_seconds,
            }),
            battery_percent: self.battery_percent,
            signal_dbm: self.probe_signal_dbm,
            docked: self.gateway_link.map(|link| matches!(link, LinkState::Docked)),
        }
    }

    /// The link's state at `now`: silent at once when the gateway reads silent, since the probe was
    /// last heard on the open connection.
    #[must_use]
    pub fn link_state(&self, now: Timestamp) -> LinkState {
        match (self.opened, self.gateway_link) {
            (Some(opened), Some(LinkState::Silent { .. })) => LinkState::Silent {
                since: self.link.last_heard().filter(|heard| *heard >= opened).unwrap_or(opened),
            },
            _ => self.link.state(now),
        }
    }

    /// When the probe was last heard, on any stream.
    #[must_use]
    pub const fn last_heard(&self) -> Option<Timestamp> {
        self.link.last_heard()
    }

    /// The signal strength of the link through which the gateway follows the probe, in dBm, as
    /// the gateway last published it on the open stream.
    #[must_use]
    pub const fn link_signal(&self) -> Option<i8> {
        self.link_signal_dbm
    }

    /// The frame problem the gateway reads, with the count of rejections in a row that raises one,
    /// since the gateway does not publish the count.
    #[must_use]
    pub const fn frame_problem(&self) -> Option<FrameProblem> {
        self.frame_problem
    }

    /// The link's tracker, which the cook events read.
    #[must_use]
    pub const fn link_tracker(&self) -> &LinkTracker {
        &self.link
    }

    /// Follows the gateway's link state, which it read at `at`.
    fn follow_gateway(&mut self, at: Timestamp) {
        if !self.stream_open {
            return;
        }
        match self.gateway_link {
            Some(LinkState::Connected | LinkState::Silent { .. }) => self.open_connection(at),
            Some(LinkState::Docked) => {
                self.open_connection(at);
                self.link.on_heard(None, true);
            }
            // Waiting is lost once the gateway has read a connection: it restarted, and forgot the
            // probe. Before then, the link has never been more than waiting, and the gateway, which
            // may have lost its probe before the stream opened, loses nothing of the client's.
            Some(LinkState::Lost | LinkState::Waiting) if self.ever_opened => {
                self.close_connection(Disconnection::Lost);
            }
            Some(LinkState::Lost | LinkState::Waiting) | None => {}
        }
    }

    /// Counts the probe as heard at `at` if the gateway reads connected on the open stream.
    fn on_event(&mut self, at: Timestamp) {
        if self.stream_open && matches!(self.gateway_link, Some(LinkState::Connected)) {
            self.link.on_heard(Some(at), false);
        }
    }

    /// Opens the tracker's connection at `at`, unless it is open.
    const fn open_connection(&mut self, at: Timestamp) {
        if self.opened.is_none() {
            self.link.on_connected(at);
            self.opened = Some(at);
            self.ever_opened = true;
        }
    }

    /// Ends the tracker's connection, if any, as `ended`.
    const fn close_connection(&mut self, ended: Disconnection) {
        self.link.on_disconnected(ended);
        self.opened = None;
    }
}

/// A text value, `None` when it is empty or reads `unknown`, and for a number.
fn text(value: Value<'_>) -> Option<&str> {
    match value {
        Value::Text(text) if !text.is_empty() && text != "unknown" => Some(text),
        Value::Text(_) | Value::Number(_) | Value::Unknown => None,
    }
}

/// A finite number, `None` for a text or no value.
fn number(value: Value<'_>) -> Option<f64> {
    match value {
        Value::Number(number) if number.is_finite() => Some(number),
        Value::Number(_) | Value::Text(_) | Value::Unknown => None,
    }
}

/// A temperature in °C, `None` unless it is a finite number in the range of `f32`.
fn celsius(value: Value<'_>) -> Option<f32> {
    #[expect(
        clippy::cast_possible_truncation,
        reason = "the gateway publishes an f32: the cast gives it back, and a value out of range \
                  turns infinite, which the check below rejects"
    )]
    let celsius = number(value)? as f32;
    celsius.is_finite().then_some(celsius)
}

/// A whole number of seconds, `None` unless it is a number in the range of `u32`.
fn seconds(value: Value<'_>) -> Option<u32> {
    let number = number(value).filter(|number| (0.0..=f64::from(u32::MAX)).contains(number))?;
    #[expect(
        clippy::cast_possible_truncation,
        clippy::cast_sign_loss,
        reason = "checked to be in the range of u32; the gateway publishes whole seconds"
    )]
    Some(number as u32)
}

/// A battery level in percent, `None` unless it is a number in the range of `u8`.
fn percent(value: Value<'_>) -> Option<u8> {
    let number = number(value).filter(|number| (0.0..=f64::from(u8::MAX)).contains(number))?;
    #[expect(
        clippy::cast_possible_truncation,
        clippy::cast_sign_loss,
        reason = "checked to be in the range of u8; the gateway publishes whole percents"
    )]
    Some(number as u8)
}

/// A signal strength in dBm, `None` unless it is a number in the range of `i8`.
fn dbm(value: Value<'_>) -> Option<i8> {
    let number = number(value)
        .filter(|number| (f64::from(i8::MIN)..=f64::from(i8::MAX)).contains(number))?;
    #[expect(
        clippy::cast_possible_truncation,
        reason = "checked to be in the range of i8; the gateway publishes whole dBm"
    )]
    Some(number as i8)
}

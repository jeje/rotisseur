//! A gateway's event stream, read as `ESPHome`'s web server writes it: an event of type `state` whose
//! data is a JSON object holding the entity's `id` and its `value`, a number for a sensor, a text for
//! a text sensor, `null` for a value the sensor does not have. On connection the server first sends a
//! `ping` that describes the device, then the state of every entity with the entity's `name`; a
//! state sent after them carries no `name`.

use std::sync::{Mutex, MutexGuard, PoisonError};

use rotisseur_core::driver::Driver;
use rotisseur_core::model::Timestamp;
use rotisseur_core::relay::{self, GatewayDevice, ProbeSign, Value};
use serde_json::Value as Json;

/// The type of the events that carry an entity's state; the others, such as `ping` and `log`, only
/// say that the stream is alive.
const STATE_EVENT: &str = "state";

/// The type of the event that describes the device when the stream opens, and of the keep-alive.
const PING_EVENT: &str = "ping";

/// How long after its opening a stream is taken to have sent every entity, if no later state has
/// said so: a gateway whose probes are all silent sends none.
const LISTING_MILLIS: u64 = 15_000;

/// The state of one entity, as an event of the stream carries it.
#[derive(Debug)]
pub(crate) struct State {
    /// The entity's id, as `{domain}/{name}` or `{domain}/{device}/{name}`.
    id: String,
    /// The entity's value: `null` when the event has none.
    value: Json,
    /// Whether the event names the entity, as those sent on connection do.
    is_named: bool,
}

impl State {
    /// The state that an event of type `event` carries in `data`; `None` for any other event, and
    /// for data that is not a JSON object holding an id.
    pub(crate) fn read(event: &str, data: &str) -> Option<Self> {
        if event != STATE_EVENT {
            return None;
        }
        let Json::Object(mut fields) = serde_json::from_str(data).ok()? else { return None };
        let Json::String(id) = fields.remove("id")? else { return None };
        Some(Self {
            id,
            value: fields.remove("value").unwrap_or(Json::Null),
            is_named: fields.contains_key("name"),
        })
    }

    /// The entity's id.
    pub(crate) fn id(&self) -> &str {
        &self.id
    }

    /// The entity's value, as the relay takes it: unknown for a null, and for anything that is
    /// neither a number nor a text.
    pub(crate) fn value(&self) -> Value<'_> {
        match &self.value {
            Json::Number(number) => number.as_f64().map_or(Value::Unknown, Value::Number),
            Json::String(text) => Value::Text(text),
            Json::Null | Json::Bool(_) | Json::Array(_) | Json::Object(_) => Value::Unknown,
        }
    }
}

/// A probe that a gateway follows, as its Driver event lists it.
#[derive(Debug, Clone, PartialEq, Eq, Hash, uniffi::Record)]
pub struct GatewayProbe {
    /// The `ESPHome` device that carries the probe's entities, as the stream names it; `None` for
    /// the gateway's own device.
    pub device: Option<String>,
    /// The key of the driver whose rules the gateway applies to the probe, which a
    /// [`ProbeMonitor`](crate::ProbeMonitor) is created with.
    pub driver_key: String,
}

impl From<relay::GatewayProbe<'_>> for GatewayProbe {
    fn from(value: relay::GatewayProbe<'_>) -> Self {
        let relay::GatewayProbe { device, driver } = value;
        Self { device: device.map(str::to_owned), driver_key: driver.key().to_owned() }
    }
}

/// The probe that an event of a gateway's stream lists, of type `event` with `data`: the device it
/// is on and its driver's key, if it is a probe's Driver event and a driver of the core has that
/// key; `None` for any other event. A client lists the gateway's probes from them, then opens a
/// monitor's stream with the device of the one it follows.
#[expect(clippy::needless_pass_by_value, reason = "UniFFI hands the text to Rust by value")]
#[uniffi::export]
#[must_use]
pub fn event_stream_probe(event: String, data: String) -> Option<GatewayProbe> {
    let state = State::read(&event, &data)?;
    relay::probe_of(state.id(), state.value()).map(Into::into)
}

/// Why a client cannot follow the probe of a gateway's device.
#[derive(Debug, Clone, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum UnfollowedReason {
    /// The device has a probe's standard entities but no driver entity, as a gateway built before
    /// Rotisseur published it: the gateway is to be updated.
    NoDriverEntity,
    /// No driver of the core has the key that the driver entity carries: the client is to be
    /// updated.
    UnknownDriver {
        /// The key, as the gateway sent it.
        key: String,
    },
}

/// A gateway's device that carries a probe which a client cannot follow.
#[derive(Debug, Clone, PartialEq, Eq, Hash, uniffi::Record)]
pub struct UnfollowedDevice {
    /// The `ESPHome` device, as the stream names it; `None` for the gateway's own device.
    pub device: Option<String>,
    /// Why the client cannot follow its probe.
    pub reason: UnfollowedReason,
}

/// What the stream has told of a device's probe so far.
#[derive(Debug)]
enum Found {
    /// Standard entities, and no driver entity yet.
    StandardEntities,
    /// A driver of the core, by its key.
    Driver(String),
    /// A driver that the core does not have, by its key.
    UnknownDriver(String),
}

/// What a gateway's stream has listed since it opened.
#[derive(Debug, Default)]
struct Listed {
    opened_at: Option<Timestamp>,
    name: Option<String>,
    /// The devices that carry a probe, in the order the stream first named them.
    devices: Vec<(Option<String>, Found)>,
    is_complete: bool,
}

impl Listed {
    fn read(&mut self, event: &str, data: &str) {
        if let Some(state) = State::read(event, data) {
            self.is_complete |= !state.is_named;
            if let Some(device) = relay::device_of(state.id(), state.value()) {
                self.find(device);
            }
        } else if let Some(title) = title(event, data) {
            self.name = Some(title);
        }
    }

    fn find(&mut self, GatewayDevice { device, sign }: GatewayDevice<'_>) {
        let found = match sign {
            ProbeSign::Driver(driver) => Found::Driver(driver.key().to_owned()),
            ProbeSign::UnknownDriver(key) => Found::UnknownDriver(key.to_owned()),
            ProbeSign::StandardEntity => Found::StandardEntities,
        };
        match self.devices.iter_mut().find(|(known, _)| known.as_deref() == device) {
            // Another entity of the device says nothing of its driver.
            Some(_) if matches!(found, Found::StandardEntities) => {}
            Some((_, known)) => *known = found,
            None => self.devices.push((device.map(str::to_owned), found)),
        }
    }

    fn tick(&mut self, now: Timestamp) {
        self.is_complete |=
            self.opened_at.is_some_and(|opened_at| now.millis_since(opened_at) >= LISTING_MILLIS);
    }
}

/// The device's name that a `ping` event gives when the stream opens; `None` for a keep-alive and
/// for any other event.
fn title(event: &str, data: &str) -> Option<String> {
    if event != PING_EVENT {
        return None;
    }
    let Json::Object(mut fields) = serde_json::from_str(data).ok()? else { return None };
    let Json::String(title) = fields.remove("title")? else { return None };
    Some(title)
}

/// The probes that a gateway follows, as the stream it opens to a client lists them: the client
/// gives it the opening of the stream, each event and the time, and reads it as it fills.
#[derive(Debug, Default, uniffi::Object)]
pub struct GatewayListing {
    listed: Mutex<Listed>,
}

impl GatewayListing {
    /// What the stream has listed. A panic in another call leaves it readable: every change to it
    /// is a whole one.
    fn listed(&self) -> MutexGuard<'_, Listed> {
        self.listed.lock().unwrap_or_else(PoisonError::into_inner)
    }
}

#[uniffi::export]
impl GatewayListing {
    /// A listing of a stream that has not opened yet.
    #[uniffi::constructor]
    #[must_use]
    pub fn new() -> Self {
        Self::default()
    }

    /// Records that the stream opened at `at_millis`. The listing starts again from nothing, as
    /// the gateway sends every entity again.
    pub fn on_opened(&self, at_millis: u64) {
        *self.listed() =
            Listed { opened_at: Some(Timestamp::from_millis(at_millis)), ..Listed::default() };
    }

    /// Reads an event of the open stream, of type `event` with `data`, received at `at_millis`, as
    /// the web server writes them.
    #[expect(clippy::needless_pass_by_value, reason = "UniFFI hands the text to Rust by value")]
    pub fn on_event(&self, event: String, data: String, at_millis: u64) {
        let mut listed = self.listed();
        listed.read(&event, &data);
        listed.tick(Timestamp::from_millis(at_millis));
    }

    /// Brings the listing to `at_millis`, which completes it at the latest 15 s after the opening.
    pub fn tick(&self, at_millis: u64) {
        self.listed().tick(Timestamp::from_millis(at_millis));
    }

    /// The gateway's name, which its stream gives first; `None` until then.
    #[must_use]
    pub fn name(&self) -> Option<String> {
        self.listed().name.clone()
    }

    /// The probes found so far that a client can follow, in the order the stream named their
    /// devices.
    #[must_use]
    pub fn probes(&self) -> Vec<GatewayProbe> {
        let listed = self.listed();
        let probes = listed.devices.iter().filter_map(|(device, found)| match found {
            Found::Driver(key) => {
                Some(GatewayProbe { device: device.clone(), driver_key: key.clone() })
            }
            Found::UnknownDriver(_) | Found::StandardEntities => None,
        });
        probes.collect()
    }

    /// The devices that carry a probe a client cannot follow, in the order the stream named them.
    /// A device without a driver entity is among them only once the listing is complete, since the
    /// driver entity may still come.
    #[must_use]
    pub fn unfollowed_devices(&self) -> Vec<UnfollowedDevice> {
        let listed = self.listed();
        let devices = listed.devices.iter().filter_map(|(device, found)| {
            let reason = match found {
                Found::UnknownDriver(key) => UnfollowedReason::UnknownDriver { key: key.clone() },
                Found::StandardEntities if listed.is_complete => UnfollowedReason::NoDriverEntity,
                Found::StandardEntities | Found::Driver(_) => return None,
            };
            Some(UnfollowedDevice { device: device.clone(), reason })
        });
        devices.collect()
    }

    /// Whether the gateway has listed every probe it follows: it has sent a state after those it
    /// sends on connection, or 15 s have passed since the stream opened.
    #[must_use]
    pub fn is_complete(&self) -> bool {
        self.listed().is_complete
    }
}

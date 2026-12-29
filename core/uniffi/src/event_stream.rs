//! A gateway's event stream, read as `ESPHome`'s web server writes it: an event of type `state` whose
//! data is a JSON object holding the entity's `id` and its `value`, a number for a sensor, a text for
//! a text sensor, `null` for a value the sensor does not have.

use rotisseur_core::driver::Driver;
use rotisseur_core::relay::{self, Value};
use serde_json::Value as Json;

/// The type of the events that carry an entity's state; the others, such as `ping` and `log`, only
/// say that the stream is alive.
const STATE_EVENT: &str = "state";

/// The state of one entity, as an event of the stream carries it.
#[derive(Debug)]
pub(crate) struct State {
    /// The entity's id, as `{domain}/{name}` or `{domain}/{device}/{name}`.
    id: String,
    /// The entity's value: `null` when the event has none.
    value: Json,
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
        Some(Self { id, value: fields.remove("value").unwrap_or(Json::Null) })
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

//! The gateway's side of its event stream: the recorded cook replayed through the gateway's engine,
//! and the events written as `ESPHome`'s web server writes them.

use rotisseur_core::AnyDriver;
use rotisseur_core::driver::Uuid;
use rotisseur_core::gateway::{
    Action, DeviceAddress, Entities, Entity, Gateway, cook_state_name, incomplete_data_name,
    link_state_name,
};
use rotisseur_core::model::Timestamp;
use rotisseur_core::thermomix_sensor::{ThermomixSensor, characteristic};
use rotisseur_testkit::{AdvertisementFixture, Event, Scan, at_seconds, recording};

pub(crate) const PROBE: &str = "thermomix-sensor";
pub(crate) const COOK: &str = "2026-12-16-tm7-cook.jsonl";

pub(crate) const DRIVER: AnyDriver = AnyDriver::ThermomixSensor(ThermomixSensor);

/// A synthetic address, locally administered: no device's.
const ADDRESS: DeviceAddress = DeviceAddress::new(0x02_00_00_00_00_01);

/// The order in which the component publishes the entities that changed.
const PUBLISH_ORDER: [Entity; 13] = [
    Entity::CoreTemperature,
    Entity::AmbientTemperature,
    Entity::TargetTemperature,
    Entity::RemainingTime,
    Entity::Estimate,
    Entity::ElapsedCookingTime,
    Entity::CookState,
    Entity::LinkState,
    Entity::IncompleteData,
    Entity::Battery,
    Entity::ProbeSignal,
    Entity::LinkSignal,
    Entity::Driver,
];

/// How often the board publishes and a client takes its timer.
const TIMER_MILLIS: u64 = 1_000;

/// How often `ESPHome`'s web server sends a keep-alive on the stream.
pub(crate) const PING_MILLIS: u64 = 10_000;

/// How long the replay runs on the timers after the recording ends: past the time after which a
/// probe not heard during a cook counts as lost.
const AFTER_END_MILLIS: u64 = 120_000;

/// The data of the event that carries `entity` with `value`, a JSON number or string, `null` for
/// none, on the gateway's own device or on `device`.
pub(crate) fn state_data(device: Option<&str>, entity: Entity, value: Option<&str>) -> String {
    format!(r#"{{"id":"{}",{}}}"#, state_id(device, entity), state_value(entity, value))
}

/// How the stream names `entity` on the gateway's own device or on `device`.
pub(crate) fn state_id(device: Option<&str>, entity: Entity) -> String {
    let (domain, name) = (domain(entity), entity.name());
    device.map_or_else(|| format!("{domain}/{name}"), |device| format!("{domain}/{device}/{name}"))
}

pub(crate) const fn domain(entity: Entity) -> &'static str {
    if entity.is_text() { "text_sensor" } else { "sensor" }
}

/// The value of `entity` and the text of its state, with the decimals and the unit that the
/// component gives it.
pub(crate) fn state_value(entity: Entity, value: Option<&str>) -> String {
    let Some(value) = value else { return r#""value":null,"state":"NA""#.to_owned() };
    let Some((unit, decimals)) = unit(entity) else {
        return format!(r#""value":"{value}","state":"{value}""#);
    };
    let number: f32 = value.parse().unwrap();
    format!(r#""value":{value},"state":"{number:.decimals$} {unit}""#)
}

/// The unit and the decimals of a sensor, as `esphome/components/rotisseur/__init__.py` declares
/// them, `None` for a text sensor.
pub(crate) const fn unit(entity: Entity) -> Option<(&'static str, usize)> {
    match entity {
        Entity::CoreTemperature | Entity::AmbientTemperature | Entity::TargetTemperature => {
            Some(("°C", 1))
        }
        Entity::RemainingTime => Some(("min", 0)),
        Entity::Estimate | Entity::ElapsedCookingTime => Some(("s", 0)),
        Entity::Battery => Some(("%", 0)),
        Entity::ProbeSignal | Entity::LinkSignal => Some(("dBm", 0)),
        Entity::CookState | Entity::LinkState | Entity::IncompleteData | Entity::Driver => None,
    }
}

/// The value of `entity` among `entities` as the web server writes it, `None` for a sensor without
/// a state. The component publishes `unknown` while the probe has reported no cook state.
fn written(entities: &Entities, entity: Entity) -> Option<String> {
    fn text(value: Option<impl ToString>) -> Option<String> {
        value.map(|value| value.to_string())
    }
    match entity {
        Entity::CoreTemperature => text(entities.core_celsius),
        Entity::AmbientTemperature => text(entities.ambient_celsius),
        Entity::TargetTemperature => text(entities.target_celsius),
        Entity::RemainingTime => text(entities.remaining_minutes),
        Entity::Estimate => text(entities.estimate_seconds),
        Entity::ElapsedCookingTime => text(entities.elapsed_cooking_seconds),
        Entity::Battery => text(entities.battery_percent),
        Entity::ProbeSignal => text(entities.signal_dbm),
        Entity::LinkSignal => text(entities.link_signal_dbm),
        Entity::CookState => Some(
            entities
                .cook_state
                .map_or("unknown", |state| cook_state_name(state).to_str().unwrap())
                .to_owned(),
        ),
        Entity::LinkState => Some(link_state_name(entities.link_state).to_str().unwrap().into()),
        Entity::IncompleteData => {
            Some(incomplete_data_name(entities.frame_problem).to_str().unwrap().into())
        }
        Entity::Driver => text(entities.driver),
    }
}

/// One instant of the replayed cook.
pub(crate) struct Moment {
    /// The time since the recording started.
    pub(crate) at_millis: u64,
    pub(crate) heard: Heard,
    /// What the gateway then publishes, in the component's order.
    pub(crate) published: Vec<(Entity, Option<String>)>,
}

/// What the gateway hears at an instant: a line of the recording, or its timer, which runs after
/// the lines of its instant.
pub(crate) enum Heard {
    Frame { characteristic: Uuid, value: Vec<u8> },
    Disconnected,
    Timer,
}

/// The recorded cook through the gateway's engine, then the timers alone until a probe counts as
/// lost.
pub(crate) fn replayed_cook() -> Vec<Moment> {
    let lines = recording(PROBE, COOK);
    let time_of = |event: &Event| match event {
        Event::Frame(frame) => frame.at(),
        Event::Disconnected { t } => at_seconds(*t),
    };
    let end = time_of(lines.last().unwrap()).plus_millis(AFTER_END_MILLIS);
    let mut steps: Vec<(Timestamp, Heard)> = lines
        .iter()
        .map(|event| {
            let heard = match event {
                Event::Frame(frame) => Heard::Frame {
                    characteristic: characteristic::named(&frame.characteristic).unwrap(),
                    value: frame.value.clone(),
                },
                Event::Disconnected { .. } => Heard::Disconnected,
            };
            (time_of(event), heard)
        })
        .collect();
    steps.extend(
        (0..=end.millis() / TIMER_MILLIS)
            .map(|n| (Timestamp::from_millis(n * TIMER_MILLIS), Heard::Timer)),
    );
    // A stable sort: the lines of an instant stay in order, before its timer.
    steps.sort_by_key(|(at, heard)| (*at, matches!(heard, Heard::Timer)));

    let charger = AdvertisementFixture::read(PROBE, "advertisement-charger.json");
    let mut gateway = Gateway::new(DRIVER, None);
    let mut connected = false;
    steps
        .into_iter()
        .map(|(at, heard)| {
            match &heard {
                Heard::Frame { characteristic, value } => {
                    if !connected {
                        let action = charger.with(Scan::Passive, |advertisement| {
                            gateway.on_advertisement(ADDRESS, advertisement)
                        });
                        assert_eq!(action, Action::Connect(ADDRESS));
                        gateway.on_connected(at);
                        connected = true;
                    }
                    // A rejected frame changes nothing but the frame problem.
                    let _ = gateway.on_frame(*characteristic, value, at);
                }
                Heard::Disconnected => {
                    gateway.on_disconnected(at);
                    connected = false;
                }
                // The recording has no silence long enough for the gateway to drop the link.
                Heard::Timer => assert_eq!(gateway.poll(at), Action::None, "at {at:?}"),
            }
            let (entities, changed) = gateway.publish(at);
            let published = PUBLISH_ORDER
                .into_iter()
                .filter(|entity| changed.contains(*entity))
                .map(|entity| (entity, written(&entities, entity)))
                .collect();
            Moment { at_millis: at.millis(), heard, published }
        })
        .collect()
}

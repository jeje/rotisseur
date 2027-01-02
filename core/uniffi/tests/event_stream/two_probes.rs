//! The stream of a gateway that follows two probes, as one client reads it from its connection on:
//! the recorded cook on both, the second started later, written byte for byte as `ESPHome`'s web
//! server writes it. The fixture `gateway-two-probes.sse` holds it, for the clients' tests.

use core::fmt::Write as _;
use std::collections::BTreeMap;
use std::{env, fs};

use rotisseur_core::gateway::Entity;
use rotisseur_testkit::fixtures_dir;

use crate::gateway::{
    Moment, PING_MILLIS, PROBE, domain, replayed_cook, state_data, state_id, state_value, unit,
};

/// The fixture's file, among the probe's.
const FIXTURE: &str = "gateway-two-probes.sse";

/// Set to any value, it makes the test write the fixture instead of comparing it.
const WRITE: &str = "ROTISSEUR_WRITE_FIXTURES";

/// The gateway's friendly name, which its greeting carries.
pub(crate) const GATEWAY_NAME: &str = "Rotisseur gateway";

/// The `ESPHome` device of the second probe; the first is on the gateway's own.
pub(crate) const SECOND_PROBE: &str = "Second probe";

/// How long after the first cook the second one starts.
const SECOND_LATER_MILLIS: u64 = 1_000_000;

/// When the client connects, on the gateway's clock, which starts with the first cook: 33 s before
/// that cook reaches its target.
const OPENED_MILLIS: u64 = 1_690_000;

/// How long the client reads the stream.
const LENGTH_MILLIS: u64 = 90_000;

/// The time from the connection to the next keep-alive, whose timer is the web server's own: short
/// enough to fall inside the listing.
const PING_AFTER_MILLIS: u64 = 40;

/// How many states of the listing the web server sends before that keep-alive.
const STATES_BEFORE_PING: usize = 10;

/// The order in which the component registers a probe's entities. The web server lists every
/// sensor, then every text sensor, each in this order.
const REGISTRATION_ORDER: [Entity; 13] = [
    Entity::CoreTemperature,
    Entity::AmbientTemperature,
    Entity::TargetTemperature,
    Entity::RemainingTime,
    Entity::Estimate,
    Entity::ElapsedCookingTime,
    Entity::Battery,
    Entity::ProbeSignal,
    Entity::LinkSignal,
    Entity::CookState,
    Entity::LinkState,
    Entity::IncompleteData,
    Entity::Driver,
];

/// The stream as its client reads it, the transfer's chunks put back together.
pub(crate) fn two_probe_stream() -> String {
    let cook = replayed_cook();
    let probes = [(None, 0), (Some(SECOND_PROBE), SECOND_LATER_MILLIS)];

    // The web server ends its response's head with an empty line of its own.
    let mut stream = "\r\n".to_owned();
    push_ping(
        &mut stream,
        OPENED_MILLIS,
        &format!(
            r#"{{"title":"{GATEWAY_NAME}","comment":"","ota":false,"log":true,"lang":"en","uptime":{}}}"#,
            OPENED_MILLIS / 1_000
        ),
    );
    let mut ping_at = OPENED_MILLIS + PING_AFTER_MILLIS;
    for (index, state) in listing(&cook, &probes).iter().enumerate() {
        if index == STATES_BEFORE_PING {
            push_keep_alive(&mut stream, &mut ping_at);
        }
        push_state(&mut stream, state);
    }

    let mut later: Vec<(u64, Option<&str>, &Moment)> = probes
        .iter()
        .flat_map(|&(device, started)| {
            cook.iter().map(move |moment| (started + moment.at_millis, device, moment))
        })
        .filter(|(at, ..)| (OPENED_MILLIS + 1..=OPENED_MILLIS + LENGTH_MILLIS).contains(at))
        .collect();
    // A stable sort: at one instant the first probe's states come first, each in its order.
    later.sort_by_key(|(at, ..)| *at);
    for (at, device, moment) in later {
        if at > ping_at {
            push_keep_alive(&mut stream, &mut ping_at);
        }
        for (entity, value) in &moment.published {
            push_state(&mut stream, &state_data(device, *entity, value.as_deref()));
        }
    }
    stream
}

/// The data of the states that the web server sends on the connection, one per entity, with the
/// last value the gateway published before it.
fn listing(cook: &[Moment], probes: &[(Option<&str>, u64)]) -> Vec<String> {
    let of_type = |is_text: bool| {
        probes.iter().flat_map(move |&(device, started)| {
            let mut values = BTreeMap::new();
            for moment in cook.iter().filter(|moment| started + moment.at_millis <= OPENED_MILLIS) {
                for (entity, value) in &moment.published {
                    values.insert(entity.name(), value.as_deref());
                }
            }
            REGISTRATION_ORDER.into_iter().filter(move |entity| entity.is_text() == is_text).map(
                move |entity| listed(device, entity, values.get(entity.name()).copied().flatten()),
            )
        })
    };
    of_type(false).chain(of_type(true)).collect()
}

/// The data of the state of `entity` in the listing: what a later state carries, and what
/// describes the entity.
pub(crate) fn listed(device: Option<&str>, entity: Entity, value: Option<&str>) -> String {
    let (id, domain, name) = (state_id(device, entity), domain(entity), entity.name());
    let device = device.map_or_else(String::new, |device| format!(r#","device":"{device}""#));
    let icon = if entity == Entity::RemainingTime { "mdi:timer" } else { "" };
    let category = if is_diagnostic(entity) { 2 } else { 0 };
    let disabled =
        if is_disabled_by_default(entity) { r#","is_disabled_by_default":true"# } else { "" };
    let state = state_value(entity, value);
    let unit = unit(entity).map_or_else(String::new, |(unit, _)| format!(r#","uom":"{unit}""#));
    format!(
        r#"{{"id":"{id}","domain":"{domain}","name":"{name}"{device},"icon":"{icon}","entity_category":{category}{disabled},{state}{unit}}}"#
    )
}

/// Whether the component declares `entity` a diagnostic one.
const fn is_diagnostic(entity: Entity) -> bool {
    match entity {
        Entity::CoreTemperature
        | Entity::AmbientTemperature
        | Entity::TargetTemperature
        | Entity::RemainingTime
        | Entity::ElapsedCookingTime
        | Entity::CookState => false,
        Entity::Estimate
        | Entity::Battery
        | Entity::ProbeSignal
        | Entity::LinkSignal
        | Entity::LinkState
        | Entity::IncompleteData
        | Entity::Driver => true,
    }
}

/// Whether the component declares `entity` disabled by default.
const fn is_disabled_by_default(entity: Entity) -> bool {
    matches!(entity, Entity::Estimate | Entity::ProbeSignal | Entity::LinkSignal)
}

/// A state's event: it has no id and no retry time.
fn push_state(stream: &mut String, data: &str) {
    write!(stream, "event: state\r\ndata: {data}\r\n\r\n").unwrap();
}

/// The keep-alive due at `at`, and the time of the next one.
fn push_keep_alive(stream: &mut String, at: &mut u64) {
    push_ping(stream, *at, &format!(r#"{{"uptime":{}}}"#, *at / 1_000));
    *at += PING_MILLIS;
}

/// A `ping` at `at`, which the gateway's clock gives as its id.
fn push_ping(stream: &mut String, at: u64, data: &str) {
    write!(stream, "retry: 30000\r\nid: {at}\r\nevent: ping\r\ndata: {data}\r\n\r\n").unwrap();
}

/// The fixture is what this generator writes, byte for byte.
#[test]
fn fixture_of_a_gateway_with_two_probes() {
    let path = fixtures_dir(PROBE).join(FIXTURE);
    let stream = two_probe_stream();
    if env::var_os(WRITE).is_some() {
        fs::write(&path, &stream).unwrap();
    }
    let fixture = fs::read_to_string(&path).unwrap_or_default();
    assert!(
        fixture == stream,
        "{FIXTURE} is stale: run just gateway-stream-fixture, and review what changed"
    );
}

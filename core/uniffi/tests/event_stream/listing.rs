//! The `core-bindings` scenarios of a gateway's listing, on the fixture of a gateway with two probes
//! and on variations of its events.

use rotisseur_core::gateway::Entity;
use rotisseur_uniffi::{GatewayListing, GatewayProbe, UnfollowedDevice, UnfollowedReason};

use crate::gateway::PROBE;
use crate::two_probes::{GATEWAY_NAME, SECOND_PROBE, listed, two_probe_stream};

/// When the stream opens, on the client's clock.
const OPENED_MILLIS: u64 = 7_000;

/// An event of the stream: its type and its data.
type Event = (String, String);

/// The events of the gateway with two probes.
fn events() -> Vec<Event> {
    let stream = two_probe_stream();
    let blocks = stream.split("\r\n\r\n").filter_map(|block| {
        let field = |name| block.lines().find_map(|line| line.strip_prefix(name));
        Some((field("event: ")?.to_owned(), field("data: ")?.to_owned()))
    });
    blocks.collect()
}

/// Whether the event is a state that the gateway sends after those it sends on connection.
fn is_later_state((event, data): &Event) -> bool {
    event == "state" && !data.contains("\"name\":")
}

/// The events that the gateway with two probes sends when a client connects, the keep-alive among
/// them.
fn events_on_connection() -> Vec<Event> {
    events().into_iter().take_while(|event| !is_later_state(event)).collect()
}

/// A listing given the opening of a stream, then `events`.
fn listing_of(events: impl IntoIterator<Item = Event>) -> GatewayListing {
    let listing = GatewayListing::new();
    listing.on_opened(OPENED_MILLIS);
    for (event, data) in events {
        listing.on_event(event, data, OPENED_MILLIS);
    }
    listing
}

/// The listing of a gateway that sends `events` on connection, before it completes and once it has.
fn completed(events: impl IntoIterator<Item = Event>) -> GatewayListing {
    let listing = listing_of(events);
    assert!(!listing.is_complete());
    listing.tick(OPENED_MILLIS + 15_000);
    assert!(listing.is_complete());
    listing
}

fn probe(device: Option<&str>) -> GatewayProbe {
    GatewayProbe { device: device.map(ToOwned::to_owned), driver_key: PROBE.to_owned() }
}

#[test]
fn gateway_with_two_probes() {
    let listing = listing_of(events());

    assert!(listing.is_complete());
    assert_eq!(listing.name().as_deref(), Some(GATEWAY_NAME));
    assert_eq!(listing.probes(), [probe(None), probe(Some(SECOND_PROBE))]);
    assert_eq!(listing.unfollowed_devices(), []);
}

#[test]
fn gateway_without_a_driver_entity() {
    let events = events_on_connection()
        .into_iter()
        .filter(|(_, data)| !data.contains(SECOND_PROBE) && !data.contains(PROBE));
    let listing = listing_of(events);
    assert_eq!(listing.unfollowed_devices(), [], "the driver entity may still come");
    listing.tick(OPENED_MILLIS + 15_000);

    assert!(listing.is_complete());
    assert_eq!(listing.probes(), []);
    assert_eq!(
        listing.unfollowed_devices(),
        [UnfollowedDevice { device: None, reason: UnfollowedReason::NoDriverEntity }]
    );
}

#[test]
fn driver_the_core_does_not_have() {
    let unknown = "unknown-probe";
    let events = events_on_connection().into_iter().map(|(event, data)| {
        if data == listed(Some(SECOND_PROBE), Entity::Driver, Some(PROBE)) {
            (event, listed(Some(SECOND_PROBE), Entity::Driver, Some(unknown)))
        } else {
            (event, data)
        }
    });
    let listing = completed(events);

    assert_eq!(listing.probes(), [probe(None)]);
    assert_eq!(
        listing.unfollowed_devices(),
        [UnfollowedDevice {
            device: Some(SECOND_PROBE.to_owned()),
            reason: UnfollowedReason::UnknownDriver { key: unknown.to_owned() },
        }]
    );
}

#[test]
fn device_that_follows_no_probe() {
    let state = |data: &str| ("state".to_owned(), data.to_owned());
    let listing = completed([
        ("ping".to_owned(), r#"{"title":"Kitchen lamp","comment":"","uptime":12}"#.to_owned()),
        state(
            r#"{"id":"sensor/Wi-Fi signal","domain":"sensor","name":"Wi-Fi signal","value":-61,"state":"-61 dBm","uom":"dBm"}"#,
        ),
        state(
            r#"{"id":"light/Lamp","domain":"light","name":"Lamp","state":"OFF","color_mode":"brightness"}"#,
        ),
        // A standard name, in a domain that no probe's entity has.
        state(
            r#"{"id":"number/Target temperature","domain":"number","name":"Target temperature","value":"21","state":"21 °C"}"#,
        ),
    ]);

    assert_eq!(listing.probes(), []);
    assert_eq!(listing.unfollowed_devices(), []);
}

#[test]
fn complete_after_the_states_sent_on_connection() {
    let on_connection = events_on_connection();
    let pings = on_connection.iter().filter(|(event, _)| event == "ping").count();
    assert_eq!(pings, 2, "the description and a keep-alive");

    let listing = listing_of(on_connection);
    assert!(!listing.is_complete());
    let (event, data) = events().into_iter().find(is_later_state).unwrap();
    listing.on_event(event, data, OPENED_MILLIS);

    assert!(listing.is_complete());
}

#[test]
fn complete_at_the_latest_15_s_after_the_opening() {
    let listing = listing_of(events_on_connection());

    listing.tick(OPENED_MILLIS + 14_000);
    assert!(!listing.is_complete());
    listing.tick(OPENED_MILLIS + 15_000);
    assert!(listing.is_complete());
}

#[test]
fn probes_found_before_the_listing_completes() {
    let on_connection = events_on_connection();
    let driver = listed(None, Entity::Driver, Some(PROBE));
    let first_driver = on_connection.iter().position(|(_, data)| *data == driver).unwrap();
    let listing = listing_of(on_connection.into_iter().take(first_driver + 1));

    assert!(!listing.is_complete());
    assert_eq!(listing.probes(), [probe(None)]);
}

#[test]
fn listing_of_a_stream_opened_again() {
    let listing = listing_of(events());
    listing.on_opened(OPENED_MILLIS + 60_000);

    assert!(!listing.is_complete());
    assert_eq!(listing.probes(), []);
}

//! The `gateway-relay` scenarios that run on the test clock, one test per scenario: a relay fed
//! with entity events as a gateway's stream carries them. The round trip of the recorded cook
//! through a gateway and a relay is in `relay_round_trip.rs`.

#![expect(
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_core::cook_events::CookEvents;
use rotisseur_core::cook_progress::{CookProgress, RemainingTime};
use rotisseur_core::driver::{Driver, FrameContent, FrameError};
use rotisseur_core::frame_problems::{FrameProblem, THRESHOLD};
use rotisseur_core::gateway::Entity;
use rotisseur_core::link::LinkState;
use rotisseur_core::model::{ChannelKind, CookState, Timestamp};
use rotisseur_core::relay::{ProbeSign, Relay, Value, device_of, entity_of, probe_of};

/// The time each scenario names T.
const T: Timestamp = Timestamp::from_millis(100_000);

/// The device the second probe's entities are on, in the two-probe scenarios.
const SECOND: &str = "Second probe";

fn after(seconds: u64) -> Timestamp {
    T.plus_millis(seconds * 1_000)
}

/// A relay on an open stream, on which the gateway's link state read connected at `at`.
fn connected_at(at: Timestamp) -> Relay {
    let mut relay = Relay::new();
    relay.on_stream_opened();
    relay.on_entity(Entity::LinkState, Value::Text("connected"), at);
    relay
}

/// A relay connected at T, whose cook is in the cooking state.
fn cooking() -> Relay {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::CookState, Value::Text("cooking"), T);
    relay
}

fn core_celsius(relay: &Relay) -> Option<f32> {
    relay.snapshot().channels.get(ChannelKind::Core).map(|channel| channel.celsius)
}

// Snapshot rebuilt from the entities

#[test]
fn elapsed_time_as_published() {
    let mut relay = cooking();
    relay.on_entity(Entity::ElapsedCookingTime, Value::Number(739.0), after(1));
    let cook = relay.snapshot().cook;
    assert_eq!(cook.map(|cook| cook.state), Some(CookState::Cooking));
    assert_eq!(cook.and_then(|cook| cook.elapsed_cooking_seconds), Some(739));
}

#[test]
fn every_value_read_as_published() {
    let mut relay = cooking();
    relay.on_entity(Entity::CoreTemperature, Value::Number(54.5), T);
    relay.on_entity(Entity::AmbientTemperature, Value::Number(181.25), T);
    relay.on_entity(Entity::TargetTemperature, Value::Number(62.0), T);
    relay.on_entity(Entity::Estimate, Value::Number(1_200.0), T);
    relay.on_entity(Entity::Battery, Value::Number(87.0), T);
    relay.on_entity(Entity::ProbeSignal, Value::Number(-71.0), T);
    let snapshot = relay.snapshot();
    assert_eq!(core_celsius(&relay), Some(54.5));
    let ambient = snapshot.channels.get(ChannelKind::Ambient);
    assert_eq!(ambient.map(|channel| channel.celsius), Some(181.25));
    assert!(snapshot.channels.iter().all(|channel| channel.measured_by_probe));
    let cook = snapshot.cook;
    assert_eq!(cook.and_then(|cook| cook.target_celsius), Some(62.0));
    assert_eq!(cook.and_then(|cook| cook.remaining_seconds), Some(1_200));
    assert_eq!(snapshot.battery_percent, Some(87));
    assert_eq!(snapshot.signal_dbm, Some(-71));
    assert_eq!(snapshot.docked, Some(false));
}

#[test]
fn channels_stamped_with_the_time_the_probe_was_last_heard() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::CoreTemperature, Value::Number(54.5), after(3));
    relay.on_other_event(after(7));
    let core = relay.snapshot().channels.get(ChannelKind::Core);
    assert_eq!(core.map(|channel| channel.received_at), Some(after(7)));
}

// Unknown never zero

#[test]
fn temperature_unknown() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::CoreTemperature, Value::Number(54.5), T);
    assert_eq!(core_celsius(&relay), Some(54.5));
    for value in [Value::Unknown, Value::Text("NA")] {
        relay.on_entity(Entity::CoreTemperature, value, after(1));
        let snapshot = relay.snapshot();
        assert_eq!(snapshot.channels.get(ChannelKind::Core), None, "{value:?}");
        assert!(snapshot.channels.iter().all(|channel| channel.celsius != 0.0), "{value:?}");
    }
}

#[test]
fn cook_state_unknown() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::CoreTemperature, Value::Number(54.5), T);
    assert_eq!(relay.snapshot().cook, None);
    for value in [Value::Text(""), Value::Text("unknown")] {
        relay.on_entity(Entity::CookState, value, after(1));
        assert_eq!(relay.snapshot().cook, None, "{value:?}");
    }
}

#[test]
fn estimate_unknown() {
    let mut relay = cooking();
    relay.on_entity(Entity::Estimate, Value::Number(1_200.0), T);
    relay.on_entity(Entity::Estimate, Value::Unknown, after(1));
    let cook = relay.snapshot().cook;
    assert_eq!(cook.and_then(|cook| cook.remaining_seconds), None);
    let mut progress = CookProgress::new();
    if let Some(cook) = cook {
        progress.update(&cook, after(1));
    }
    assert!(matches!(progress.remaining_time(after(1)), RemainingTime::Estimating { .. }));
}

#[test]
fn battery_and_signals_unknown() {
    let relay = connected_at(T);
    let snapshot = relay.snapshot();
    assert_eq!(snapshot.battery_percent, None);
    assert_eq!(snapshot.signal_dbm, None);
    assert_eq!(relay.link_signal(), None);
}

#[test]
fn a_number_out_of_range_or_of_the_wrong_kind_is_unknown() {
    let mut relay = cooking();
    relay.on_entity(Entity::Battery, Value::Number(-1.0), T);
    relay.on_entity(Entity::ProbeSignal, Value::Number(-300.0), T);
    relay.on_entity(Entity::Estimate, Value::Text("1200"), T);
    relay.on_entity(Entity::CoreTemperature, Value::Number(f64::NAN), T);
    relay.on_entity(Entity::CookState, Value::Number(2.0), T);
    let snapshot = relay.snapshot();
    assert_eq!(snapshot.battery_percent, None);
    assert_eq!(snapshot.signal_dbm, None);
    assert_eq!(snapshot.channels.get(ChannelKind::Core), None);
    assert_eq!(snapshot.cook, None);
}

// Link signal relayed

#[test]
fn link_signal_read() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::LinkSignal, Value::Number(-60.0), after(1));
    assert_eq!(relay.link_signal(), Some(-60));
    relay.on_entity(Entity::LinkSignal, Value::Unknown, after(2));
    assert_eq!(relay.link_signal(), None);
}

#[test]
fn stream_closes_with_a_link_signal() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::LinkSignal, Value::Number(-60.0), after(1));
    relay.on_stream_closed();
    assert_eq!(relay.link_signal(), None);
}

// Heard while the gateway hears the probe

#[test]
fn keep_alive_while_connected() {
    let mut relay = connected_at(T);
    for seconds in [5, 15, 25] {
        relay.on_other_event(after(seconds));
    }
    assert_eq!(relay.link_state(after(25)), LinkState::Connected);
    assert_eq!(relay.last_heard(), Some(after(25)));
}

#[test]
fn events_while_the_gateway_hears_nothing() {
    let mut relay = connected_at(Timestamp::from_millis(90_000));
    relay.on_entity(Entity::LinkState, Value::Text("silent"), T);
    relay.on_other_event(after(5));
    relay.on_entity(Entity::CoreTemperature, Value::Number(54.5), after(10));
    assert!(relay.last_heard() < Some(T));
}

#[test]
fn nothing_heard_before_the_gateway_reads_connected() {
    let mut relay = Relay::new();
    relay.on_stream_opened();
    relay.on_entity(Entity::CoreTemperature, Value::Number(54.5), T);
    relay.on_other_event(after(1));
    assert_eq!(relay.last_heard(), None);
    assert_eq!(relay.link_state(after(1)), LinkState::Waiting);
}

// Silent stream

#[test]
fn stream_goes_quiet() {
    let relay = connected_at(T);
    assert_eq!(relay.link_state(T.plus_millis(29_999)), LinkState::Connected);
    assert_eq!(relay.link_state(T.plus_millis(30_000)), LinkState::Silent { since: T });
}

#[test]
fn gateway_link_silent() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::LinkState, Value::Text("silent"), after(10));
    assert_eq!(relay.link_state(after(10)), LinkState::Silent { since: T });
}

#[test]
fn heard_again_after_silent() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::LinkState, Value::Text("silent"), after(10));
    relay.on_entity(Entity::LinkState, Value::Text("connected"), after(12));
    assert_eq!(relay.link_state(after(12)), LinkState::Connected);
    assert_eq!(relay.last_heard(), Some(after(12)));
}

// Lost with the gateway or the stream

#[test]
fn gateway_loses_the_probe() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::LinkState, Value::Text("lost"), after(1));
    assert_eq!(relay.link_state(after(1)), LinkState::Lost);
}

#[test]
fn gateway_restarts() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::LinkState, Value::Text("waiting"), after(1));
    assert_eq!(relay.link_state(after(1)), LinkState::Lost);
}

#[test]
fn stream_closes() {
    let mut relay = connected_at(T);
    relay.on_other_event(after(4));
    relay.on_stream_closed();
    assert_eq!(relay.link_state(after(5)), LinkState::Lost);
    assert_eq!(relay.last_heard(), Some(after(4)));
}

#[test]
fn stream_reopens() {
    let mut relay = connected_at(T);
    relay.on_stream_closed();
    relay.on_stream_opened();
    relay.on_entity(Entity::LinkState, Value::Text("connected"), after(20));
    assert_eq!(relay.link_state(after(20)), LinkState::Connected);
}

#[test]
fn waiting_before_any_connection() {
    let mut relay = Relay::new();
    relay.on_stream_opened();
    relay.on_entity(Entity::LinkState, Value::Text("waiting"), T);
    assert_eq!(relay.link_state(T), LinkState::Waiting);
    relay.on_stream_closed();
    assert_eq!(relay.link_state(after(1)), LinkState::Waiting);
}

#[test]
fn lost_before_any_connection() {
    let mut relay = Relay::new();
    let mut events = CookEvents::new();
    relay.on_stream_opened();
    relay.on_entity(Entity::CookState, Value::Text("cooking"), T);
    relay.on_entity(Entity::LinkState, Value::Text("lost"), T);
    assert_eq!(relay.link_state(T), LinkState::Waiting);
    assert_eq!(events.on_snapshot(&relay.snapshot(), T, relay.link_tracker()).count(), 0);
    assert_eq!(events.tick(after(600), relay.link_tracker()).count(), 0);
    assert_eq!(relay.link_state(after(600)), LinkState::Waiting);
}

// Docked through the gateway

#[test]
fn probe_back_in_its_charger() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::LinkState, Value::Text("docked"), after(1));
    assert_eq!(relay.link_state(after(1)), LinkState::Docked);
    assert_eq!(relay.snapshot().docked, Some(true));
    relay.on_stream_closed();
    assert_eq!(relay.link_state(after(60)), LinkState::Docked);
}

// Frame problem relayed

#[test]
fn cut_status_frames_on_the_gateway() {
    let mut relay = connected_at(T);
    assert_eq!(relay.frame_problem(), None);
    relay.on_entity(Entity::IncompleteData, Value::Text("F1 · status"), after(1));
    let problem = relay.frame_problem();
    assert!(matches!(
        problem,
        Some(FrameProblem {
            content: FrameContent::CookStatus,
            error: FrameError::WrongLength { .. },
            rejected_in_a_row: THRESHOLD,
        })
    ));
}

#[test]
fn problem_cleared() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::IncompleteData, Value::Text("F1 · status"), after(1));
    relay.on_entity(Entity::IncompleteData, Value::Text("none"), after(2));
    assert_eq!(relay.frame_problem(), None);
}

// One probe's standard entities

#[test]
fn another_entity() {
    let mut relay = connected_at(T);
    relay.on_entity(Entity::CoreTemperature, Value::Number(54.5), T);
    let id = "sensor/Grill temperature";
    match entity_of(id, None) {
        Some(entity) => relay.on_entity(entity, Value::Number(0.0), after(5)),
        None => relay.on_other_event(after(5)),
    }
    assert_eq!(core_celsius(&relay), Some(54.5));
    assert_eq!(relay.last_heard(), Some(after(5)));
}

#[test]
fn entity_ids_on_each_device() {
    assert_eq!(entity_of("sensor/Core temperature", None), Some(Entity::CoreTemperature));
    assert_eq!(
        entity_of("text_sensor/Second probe/Link state", Some(SECOND)),
        Some(Entity::LinkState)
    );
    assert_eq!(entity_of("sensor/Second probe/Core temperature", None), None);
    assert_eq!(entity_of("sensor/Core temperature", Some(SECOND)), None);
    assert_eq!(entity_of("text_sensor/Core temperature", None), None);
    assert_eq!(entity_of("sensor/Link state", None), None);
    assert_eq!(entity_of("binary_sensor/Core temperature", None), None);
    assert_eq!(entity_of("Core temperature", None), None);
    for entity in Entity::ALL {
        let domain = if entity.is_text() { "text_sensor" } else { "sensor" };
        let id = format!("{domain}/{SECOND}/{}", entity.name());
        assert_eq!(entity_of(&id, Some(SECOND)), Some(entity), "{id}");
    }
}

#[test]
fn two_probes_on_one_gateway() {
    let mut first = connected_at(T);
    first.on_entity(Entity::CoreTemperature, Value::Number(54.5), T);
    let mut second = connected_at(T);
    let events = [
        ("sensor/Second probe/Core temperature", Value::Number(80.0)),
        ("text_sensor/Second probe/Cook state", Value::Text("cooking")),
        ("text_sensor/Second probe/Link state", Value::Text("lost")),
    ];
    for (id, value) in events {
        for (relay, device) in [(&mut first, None), (&mut second, Some(SECOND))] {
            match entity_of(id, device) {
                Some(entity) => relay.on_entity(entity, value, after(1)),
                None => relay.on_other_event(after(1)),
            }
        }
    }
    assert_eq!(core_celsius(&first), Some(54.5));
    assert_eq!(first.snapshot().cook, None);
    assert_eq!(first.link_state(after(1)), LinkState::Connected);
    assert_eq!(core_celsius(&second), Some(80.0));
    assert_eq!(second.link_state(after(1)), LinkState::Lost);
}

// Probes of a gateway listed

#[test]
fn two_probes_listed() {
    let states = [
        ("sensor/Core temperature", Value::Number(54.5)),
        ("sensor/Second probe/Core temperature", Value::Number(80.0)),
        ("sensor/Probe battery", Value::Number(87.0)),
        ("text_sensor/Cook state", Value::Text("cooking")),
        ("text_sensor/Link state", Value::Text("connected")),
        ("text_sensor/Driver", Value::Text("thermomix-sensor")),
        ("text_sensor/Second probe/Link state", Value::Text("waiting")),
        ("text_sensor/Second probe/Driver", Value::Text("thermomix-sensor")),
        ("sensor/Driver", Value::Number(1.0)),
    ];
    let probes: Vec<_> = states.iter().filter_map(|(id, value)| probe_of(id, *value)).collect();
    let devices: Vec<_> = probes.iter().map(|probe| probe.device).collect();
    assert_eq!(devices, [None, Some(SECOND)]);
    assert!(probes.iter().all(|probe| probe.driver.key() == "thermomix-sensor"));
}

#[test]
fn driver_the_core_does_not_have() {
    let (id, value) = ("text_sensor/Second probe/Driver", Value::Text("unknown-probe"));
    assert!(probe_of(id, value).is_none());
    let device = device_of(id, value).unwrap();
    assert_eq!(device.device, Some(SECOND));
    assert!(matches!(device.sign, ProbeSign::UnknownDriver("unknown-probe")));
}

#[test]
fn standard_entities_without_a_driver_entity() {
    let states = [
        ("sensor/Core temperature", Value::Number(54.5)),
        ("sensor/Ambient temperature", Value::Number(181.25)),
        ("text_sensor/Cook state", Value::Text("cooking")),
        ("text_sensor/Link state", Value::Text("connected")),
        ("sensor/Grill temperature", Value::Number(210.0)),
        ("sensor/Driver", Value::Number(1.0)),
    ];
    assert!(states.iter().all(|(id, value)| probe_of(id, *value).is_none()));
    let devices: Vec<_> = states.iter().filter_map(|(id, value)| device_of(id, *value)).collect();
    assert_eq!(devices.len(), 4);
    assert!(devices.iter().all(|found| found.device.is_none()));
    assert!(devices.iter().all(|found| matches!(found.sign, ProbeSign::StandardEntity)));
}

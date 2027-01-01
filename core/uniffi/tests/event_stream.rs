//! The `core-bindings` scenarios of a probe monitor fed by a gateway's event stream: the recorded
//! cook through a gateway's stream against the same frames given to another monitor, another
//! probe's events, events the monitor cannot read, the link signal, and the probe that an event
//! names. Every event is written as `ESPHome`'s web server writes it.

#![expect(
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_core::AnyDriver;
use rotisseur_core::driver::Driver;
use rotisseur_core::gateway::{
    Action, DeviceAddress, Entities, Entity, Gateway, UNPUBLISHED_RAW, cook_state_name,
    incomplete_data_name, link_state_name,
};
use rotisseur_core::model::Timestamp;
use rotisseur_core::thermomix_sensor::{ThermomixSensor, characteristic};
use rotisseur_testkit::{AdvertisementFixture, Event, Scan, at_seconds, frames, recording};
use rotisseur_uniffi::{
    ChannelKind, CookEvent, CookState, CookStatus, GatewayProbe, LinkState, ProbeMonitor, Snapshot,
    event_stream_probe,
};

const PROBE: &str = "thermomix-sensor";
const COOK: &str = "2026-12-16-tm7-cook.jsonl";

/// A synthetic address, locally administered: no device's.
const FIRST: DeviceAddress = DeviceAddress::new(0x02_00_00_00_00_01);

const DRIVER: AnyDriver = AnyDriver::ThermomixSensor(ThermomixSensor);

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

/// How often the board publishes and both clients take their timer.
const TIMER_MILLIS: u64 = 1_000;

/// How often `ESPHome`'s web server sends a keep-alive on the stream.
const PING_MILLIS: u64 = 10_000;

/// How long the replay runs on the timers after the recording ends: past the time after which a
/// probe not heard during a cook counts as lost.
const AFTER_END_MILLIS: u64 = 120_000;

/// The tolerance of the spec on temperatures, in °C.
const TOLERANCE_CELSIUS: f32 = 0.005;

/// The data of the event that carries `entity` with `value`, a JSON number or string, `null` for
/// none, on the gateway's own device or on `device`.
fn state_data(device: Option<&str>, entity: Entity, value: Option<&str>) -> String {
    let domain = if entity.is_text() { "text_sensor" } else { "sensor" };
    let name = entity.name();
    let id = device.map_or_else(|| format!("{domain}/{name}"), |d| format!("{domain}/{d}/{name}"));
    match (value, entity.is_text()) {
        (Some(text), true) => format!(r#"{{"id":"{id}","value":"{text}","state":"{text}"}}"#),
        (Some(number), false) => format!(r#"{{"id":"{id}","value":{number},"state":"{number}"}}"#),
        (None, _) => format!(r#"{{"id":"{id}","value":null,"state":"NA"}}"#),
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

/// A probe monitor and the events it raised, with their time.
struct Client {
    monitor: ProbeMonitor,
    raised: Vec<(u64, CookEvent)>,
}

impl Client {
    fn new() -> Self {
        Self { monitor: ProbeMonitor::new(PROBE.to_owned()).unwrap(), raised: Vec::new() }
    }

    fn record(&mut self, at: u64, events: Vec<CookEvent>) {
        self.raised.extend(events.into_iter().map(|event| (at, event)));
    }

    fn state(&mut self, data: String, at: u64) {
        let events = self.monitor.on_event_stream_event("state".to_owned(), data, at);
        self.record(at, events);
    }

    fn ping(&mut self, at: u64) {
        let events = self.monitor.on_event_stream_event("ping".to_owned(), String::new(), at);
        self.record(at, events);
    }

    fn tick(&mut self, at: u64) {
        let events = self.monitor.tick(at);
        self.record(at, events);
    }
}

/// Publishes what changed at `at`, in the component's order, to `streamed`.
fn publish(gateway: &mut Gateway, streamed: &mut Client, at: Timestamp) {
    let (entities, changed) = gateway.publish(at);
    for entity in PUBLISH_ORDER.into_iter().filter(|entity| changed.contains(*entity)) {
        let data = state_data(None, entity, written(&entities, entity).as_deref());
        streamed.state(data, at.millis());
    }
}

/// The cook status as the stream carries it: an unrecognized state without its raw value.
fn published(cook: Option<CookStatus>) -> Option<CookStatus> {
    cook.map(|cook| match cook.state {
        CookState::Unknown { .. } => {
            CookStatus { state: CookState::Unknown { raw: UNPUBLISHED_RAW }, ..cook }
        }
        _ => cook,
    })
}

fn assert_close(streamed: Option<f32>, framed: Option<f32>, what: &str) {
    match (streamed, framed) {
        (Some(streamed), Some(framed)) => assert!(
            (streamed - framed).abs() <= TOLERANCE_CELSIUS,
            "{what}: {streamed} °C through the stream, {framed} °C from frames"
        ),
        _ => assert_eq!(streamed.is_some(), framed.is_some(), "{what}: one side has none"),
    }
}

fn celsius(snapshot: &Snapshot, kind: ChannelKind) -> Option<f32> {
    snapshot.channels.iter().find(|channel| channel.kind == kind).map(|channel| channel.celsius)
}

fn assert_same_values(streamed: &ProbeMonitor, framed: &ProbeMonitor, at: u64) {
    let (got, want) = (streamed.snapshot(), framed.snapshot());
    assert_eq!(got.cook, published(want.cook), "cook at {at} ms");
    assert_eq!(got.battery_percent, want.battery_percent, "battery at {at} ms");
    assert_eq!(got.signal_dbm, want.signal_dbm, "signal at {at} ms");
    for kind in [ChannelKind::Core, ChannelKind::Ambient] {
        assert_close(celsius(&got, kind), celsius(&want, kind), &format!("{kind:?} at {at} ms"));
    }
    assert_eq!(streamed.remaining_time(at), framed.remaining_time(at), "remaining at {at} ms");
    assert_close(
        streamed.start_core_celsius(),
        framed.start_core_celsius(),
        &format!("start core at {at} ms"),
    );
}

fn assert_same_events(streamed: &[(u64, CookEvent)], framed: &[(u64, CookEvent)]) {
    assert_eq!(streamed.len(), framed.len(), "{streamed:#?}\n{framed:#?}");
    for ((streamed_at, streamed), (framed_at, framed)) in streamed.iter().zip(framed) {
        let what = format!("{framed:?} at {framed_at} ms");
        assert_eq!(streamed_at, framed_at, "{what}");
        match (streamed, framed) {
            (
                CookEvent::CookEnded { summary: streamed },
                CookEvent::CookEnded { summary: framed },
            ) => {
                assert_close(streamed.target_celsius, framed.target_celsius, &what);
                assert_eq!(streamed.target_reached, framed.target_reached, "{what}");
                assert_eq!(
                    streamed.time_to_target_seconds, framed.time_to_target_seconds,
                    "{what}"
                );
                assert_close(streamed.peak_core_celsius, framed.peak_core_celsius, &what);
            }
            _ => assert_eq!(streamed, framed, "{what}"),
        }
    }
}

/// One instant of the replay: a line of the recording, or the timer, which runs after the lines
/// of its instant.
enum Step<'a> {
    Recorded(&'a Event),
    Timer,
}

#[test]
fn recorded_cook_through_a_gateways_stream() {
    let lines = recording(PROBE, COOK);
    let time_of = |event: &Event| match event {
        Event::Frame(frame) => frame.at(),
        Event::Disconnected { t } => at_seconds(*t),
    };
    let end = time_of(lines.last().unwrap()).plus_millis(AFTER_END_MILLIS);
    let mut steps: Vec<(Timestamp, Step<'_>)> =
        lines.iter().map(|event| (time_of(event), Step::Recorded(event))).collect();
    steps.extend(
        (0..=end.millis() / TIMER_MILLIS)
            .map(|n| (Timestamp::from_millis(n * TIMER_MILLIS), Step::Timer)),
    );
    // A stable sort: the lines of an instant stay in order, before its timer.
    steps.sort_by_key(|(at, step)| (*at, matches!(step, Step::Timer)));

    let charger = AdvertisementFixture::read(PROBE, "advertisement-charger.json");
    let mut gateway = Gateway::new(DRIVER, None);
    let mut connected = false;
    let mut framed = Client::new();
    let mut streamed = Client::new();
    let opened = streamed.monitor.on_event_stream_opened(None, 0);
    streamed.record(0, opened);

    for (at, step) in steps {
        let millis = at.millis();
        match step {
            Step::Recorded(Event::Frame(frame)) => {
                if !connected {
                    let action = charger.with(Scan::Passive, |advertisement| {
                        gateway.on_advertisement(FIRST, advertisement)
                    });
                    assert_eq!(action, Action::Connect(FIRST));
                    gateway.on_connected(at);
                    connected = true;
                }
                let uuid = characteristic::named(&frame.characteristic).unwrap();
                // A rejected frame changes nothing but the frame problem, on either side.
                if let Ok(events) = framed.monitor.on_frame(uuid, frame.value.clone(), millis) {
                    framed.record(millis, events);
                }
                let _ = gateway.on_frame(uuid, &frame.value, at);
            }
            Step::Recorded(Event::Disconnected { .. }) => {
                framed.monitor.on_disconnected(millis);
                gateway.on_disconnected(at);
                connected = false;
            }
            Step::Timer => {
                // The recording has no silence long enough for the gateway to drop the link.
                assert_eq!(gateway.poll(at), Action::None, "at {millis} ms");
                if millis.is_multiple_of(PING_MILLIS) {
                    streamed.ping(millis);
                }
            }
        }
        publish(&mut gateway, &mut streamed, at);
        if matches!(step, Step::Timer) {
            framed.tick(millis);
            streamed.tick(millis);
        }
        assert_same_values(&streamed.monitor, &framed.monitor, millis);
    }

    assert_same_events(&streamed.raised, &framed.raised);
    assert!(
        framed.raised.iter().any(|(_, event)| matches!(event, CookEvent::CookEnded { .. })),
        "the recorded cook ends"
    );
}

/// A monitor that follows the probe on the gateway's own device, its cook under way.
fn following_a_cook() -> ProbeMonitor {
    let monitor = ProbeMonitor::new(PROBE.to_owned()).unwrap();
    let _ = monitor.on_event_stream_opened(None, 1_000);
    for (entity, value) in [
        (Entity::LinkState, "connected"),
        (Entity::CookState, "cooking"),
        (Entity::TargetTemperature, "56"),
        (Entity::CoreTemperature, "41.5"),
        (Entity::AmbientTemperature, "88.25"),
        (Entity::Battery, "80"),
        (Entity::ProbeSignal, "-70"),
        (Entity::LinkSignal, "-60"),
    ] {
        let data = state_data(None, entity, Some(value));
        let _ = monitor.on_event_stream_event("state".to_owned(), data, 2_000);
    }
    monitor
}

/// What a client reads of a monitor at `now`, without the time each channel was received at:
/// every event of the stream counts as hearing the probe while the gateway reads it connected.
fn readings(monitor: &ProbeMonitor, now: u64) -> (Snapshot, LinkState, Option<i8>) {
    let mut snapshot = monitor.snapshot();
    for channel in &mut snapshot.channels {
        channel.received_at_millis = 0;
    }
    (snapshot, monitor.link_state(now), monitor.link_signal())
}

#[test]
fn a_monitor_reads_the_values_of_its_probe() {
    let monitor = following_a_cook();
    let snapshot = monitor.snapshot();
    assert_eq!(celsius(&snapshot, ChannelKind::Core), Some(41.5));
    assert_eq!(celsius(&snapshot, ChannelKind::Ambient), Some(88.25));
    assert_eq!(snapshot.cook.map(|cook| cook.state), Some(CookState::Cooking));
    assert_eq!(snapshot.cook.and_then(|cook| cook.target_celsius), Some(56.0));
    assert_eq!(snapshot.battery_percent, Some(80));
    assert_eq!(snapshot.signal_dbm, Some(-70));
    assert_eq!(monitor.link_state(2_000), LinkState::Connected);
    assert_eq!(monitor.last_heard_millis(), Some(2_000));
}

#[test]
fn a_sensor_without_a_state_clears_its_value() {
    let monitor = following_a_cook();
    let data = state_data(None, Entity::CoreTemperature, None);
    let _ = monitor.on_event_stream_event("state".to_owned(), data, 3_000);
    assert_eq!(celsius(&monitor.snapshot(), ChannelKind::Core), None);
    assert_eq!(celsius(&monitor.snapshot(), ChannelKind::Ambient), Some(88.25));
}

#[test]
fn a_text_sensor_without_a_state_clears_its_value() {
    for text in ["", "unknown"] {
        let monitor = following_a_cook();
        let data = state_data(None, Entity::CookState, Some(text));
        let _ = monitor.on_event_stream_event("state".to_owned(), data, 3_000);
        assert_eq!(monitor.snapshot().cook.map(|cook| cook.state), None, "{text:?}");
    }
}

#[test]
fn another_probes_events_change_nothing() {
    let monitor = following_a_cook();
    let before = readings(&monitor, 3_000);
    for (entity, value) in [
        (Entity::CoreTemperature, "72"),
        (Entity::LinkState, "lost"),
        (Entity::CookState, "ended"),
        (Entity::LinkSignal, "-90"),
    ] {
        let data = state_data(Some("Second probe"), entity, Some(value));
        let raised = monitor.on_event_stream_event("state".to_owned(), data, 3_000);
        assert_eq!(raised, Vec::new(), "{entity:?}");
    }
    assert_eq!(readings(&monitor, 3_000), before);
    assert_eq!(monitor.link_state(3_000), LinkState::Connected);
    // The gateway still reads its own probe connected, and is heard.
    assert_eq!(monitor.last_heard_millis(), Some(3_000));
}

#[test]
fn events_the_monitor_cannot_read_change_nothing() {
    let monitor = following_a_cook();
    let before = readings(&monitor, 3_000);
    for (event, data) in [
        ("log", "[I][rotisseur:042]: probe connected"),
        ("ping", ""),
        ("state", "not JSON"),
        ("state", ""),
        ("state", "[1, 2]"),
        ("state", r#"{"value":41.5,"state":"41.5 °C"}"#),
        ("state", r#"{"id":7,"value":41.5}"#),
        ("state", r#"{"id":"sensor/Oven temperature","value":180,"state":"180 °C"}"#),
        ("state", r#"{"id":"text_sensor/Core temperature","value":"72","state":"72"}"#),
        ("state", r#"{"id":"sensor/Core temperature","value":"hot","state":"hot"}"#),
        ("state", r#"{"id":"sensor/Core temperature","value":true}"#),
    ] {
        let raised = monitor.on_event_stream_event(event.to_owned(), data.to_owned(), 3_000);
        assert_eq!(raised, Vec::new(), "{event}: {data}");
        // A sensor event of an unreadable value clears its value, as one without a state does.
        if !data.contains(r#""id":"sensor/Core temperature""#) {
            assert_eq!(readings(&monitor, 3_000), before, "{event}: {data}");
        }
    }
}

#[test]
fn nothing_happens_before_a_stream_opens() {
    let monitor = ProbeMonitor::new(PROBE.to_owned()).unwrap();
    let data = state_data(None, Entity::CoreTemperature, Some("41.5"));
    assert_eq!(monitor.on_event_stream_event("state".to_owned(), data, 1_000), Vec::new());
    assert_eq!(monitor.on_event_stream_closed(2_000), Vec::new());
    assert_eq!(monitor.snapshot().channels, Vec::new());
    assert_eq!(monitor.link_state(2_000), LinkState::Waiting);
}

#[test]
fn link_signal_through_the_monitor() {
    let streamed = following_a_cook();
    assert_eq!(streamed.link_signal(), Some(-60));

    let framed = ProbeMonitor::new(PROBE.to_owned()).unwrap();
    let frame = frames(PROBE, COOK, "EstimatorCookStatus").into_iter().next().unwrap();
    let uuid = characteristic::named(&frame.characteristic).unwrap();
    let at = frame.at().millis();
    let _ = framed.on_frame(uuid, frame.value, at).unwrap();
    assert_eq!(framed.link_signal(), None);

    let _ = streamed.on_event_stream_closed(3_000);
    assert_eq!(streamed.link_signal(), None);
}

#[test]
fn closing_the_stream_loses_the_probe_and_keeps_its_values() {
    let monitor = following_a_cook();
    let before = monitor.snapshot();
    let _ = monitor.on_event_stream_closed(3_000);
    assert_eq!(monitor.link_state(3_000), LinkState::Lost);
    // The values stay as last published; where the probe sits is no longer read.
    assert_eq!(monitor.snapshot(), Snapshot { docked: None, ..before });
}

#[test]
fn probe_named_by_an_event() {
    let read = |device: Option<&str>, entity: Entity, value: &str| {
        event_stream_probe("state".to_owned(), state_data(device, entity, Some(value)))
    };
    let key = DRIVER.key().to_owned();
    assert_eq!(
        read(Some("Second probe"), Entity::Driver, PROBE),
        Some(GatewayProbe { device: Some("Second probe".to_owned()), driver_key: key.clone() })
    );
    assert_eq!(
        read(None, Entity::Driver, PROBE),
        Some(GatewayProbe { device: None, driver_key: key })
    );
    assert_eq!(read(None, Entity::LinkState, "connected"), None);
    assert_eq!(read(None, Entity::Driver, "no-such-probe"), None);
    let log = event_stream_probe("log".to_owned(), state_data(None, Entity::Driver, Some(PROBE)));
    assert_eq!(log, None);
}

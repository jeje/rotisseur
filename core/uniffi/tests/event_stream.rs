//! The `core-bindings` scenarios of a probe monitor fed by a gateway's event stream: the recorded
//! cook through a gateway's stream against the same frames given to another monitor, another
//! probe's events, events the monitor cannot read, the link signal, and the probe that an event
//! names. Every event is written as `ESPHome`'s web server writes it.

#![expect(
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

#[path = "event_stream/gateway.rs"]
mod gateway;
#[path = "event_stream/listing.rs"]
mod listing;
#[path = "event_stream/two_probes.rs"]
mod two_probes;

use rotisseur_core::driver::Driver;
use rotisseur_core::gateway::{Entity, UNPUBLISHED_RAW};
use rotisseur_core::thermomix_sensor::characteristic;
use rotisseur_testkit::frames;
use rotisseur_uniffi::{
    ChannelKind, CookEvent, CookState, CookStatus, GatewayProbe, LinkState, ProbeMonitor, Snapshot,
    event_stream_probe,
};

use crate::gateway::{COOK, DRIVER, Heard, Moment, PING_MILLIS, PROBE, replayed_cook, state_data};

/// The tolerance of the spec on temperatures, in °C.
const TOLERANCE_CELSIUS: f32 = 0.005;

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

    /// Opens the stream of the probe on `device`.
    fn open_stream(&mut self, device: Option<&str>, at: u64) {
        let events = self.monitor.on_event_stream_opened(device.map(ToOwned::to_owned), at);
        self.record(at, events);
    }

    /// What the gateway sends at `at` for the probe on `device`, then the client's timer.
    fn follow_stream(&mut self, moment: &Moment, device: Option<&str>, at: u64) {
        if matches!(moment.heard, Heard::Timer) && moment.at_millis.is_multiple_of(PING_MILLIS) {
            let events = self.monitor.on_event_stream_event("ping".to_owned(), String::new(), at);
            self.record(at, events);
        }
        for (entity, value) in &moment.published {
            let data = state_data(device, *entity, value.as_deref());
            let events = self.monitor.on_event_stream_event("state".to_owned(), data, at);
            self.record(at, events);
        }
        self.tick(moment, at);
    }

    /// What the probe itself sends at `at`, then the client's timer.
    fn follow_frames(&mut self, moment: &Moment, at: u64) {
        match &moment.heard {
            Heard::Frame { characteristic, value } => {
                // A rejected frame changes nothing but the frame problem.
                if let Ok(events) = self.monitor.on_frame(*characteristic, value.clone(), at) {
                    self.record(at, events);
                }
            }
            Heard::Disconnected => {
                self.monitor.on_disconnected(at);
            }
            Heard::Timer => {}
        }
        self.tick(moment, at);
    }

    fn tick(&mut self, moment: &Moment, at: u64) {
        if matches!(moment.heard, Heard::Timer) {
            let events = self.monitor.tick(at);
            self.record(at, events);
        }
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

#[test]
fn recorded_cook_through_a_gateways_stream() {
    let mut framed = Client::new();
    let mut streamed = Client::new();
    streamed.open_stream(None, 0);
    for moment in replayed_cook() {
        let at = moment.at_millis;
        framed.follow_frames(&moment, at);
        streamed.follow_stream(&moment, None, at);
        assert_same_values(&streamed.monitor, &framed.monitor, at);
    }

    assert_same_events(&streamed.raised, &framed.raised);
    assert!(
        framed.raised.iter().any(|(_, event)| matches!(event, CookEvent::CookEnded { .. })),
        "the recorded cook ends"
    );
}

/// The recorded cook cut in two at half of its time, its cook under way.
fn half_cooks() -> (Vec<Moment>, Vec<Moment>) {
    let mut first = replayed_cook();
    let half = first.last().unwrap().at_millis / 2;
    let rest = first.split_off(first.partition_point(|moment| moment.at_millis < half));
    (first, rest)
}

/// What a client reads of a monitor at `now`, in full.
fn everything(monitor: &ProbeMonitor, now: u64) -> impl PartialEq + core::fmt::Debug {
    (
        monitor.snapshot(),
        monitor.remaining_time(now),
        monitor.link_state(now),
        monitor.link_signal(),
        monitor.frame_problem(),
        monitor.start_core_celsius(),
    )
}

#[test]
fn frames_after_a_stream() {
    let (first, rest) = half_cooks();
    let mut client = Client::new();
    client.open_stream(None, 0);
    for moment in &first {
        client.follow_stream(moment, None, moment.at_millis);
    }
    let opened = rest.first().unwrap().at_millis;
    let monitor = client.monitor;
    let _ = monitor.on_event_stream_closed(opened);
    assert!(monitor.cook_under_way());
    let end = rest.last().unwrap().at_millis;
    let left = everything(&monitor, end);

    monitor.on_connected(opened);
    for moment in &rest {
        match &moment.heard {
            Heard::Frame { characteristic, value } => {
                let raised =
                    monitor.on_frame(*characteristic, value.clone(), moment.at_millis).unwrap();
                assert_eq!(raised, Vec::new());
            }
            Heard::Disconnected => assert_eq!(monitor.on_disconnected(moment.at_millis), None),
            Heard::Timer => {}
        }
        assert_eq!(monitor.link_state(moment.at_millis), LinkState::Lost);
    }
    assert_eq!(everything(&monitor, end), left);
}

#[test]
fn stream_after_frames() {
    let (first, rest) = half_cooks();
    let mut client = Client::new();
    for moment in &first {
        client.follow_frames(moment, moment.at_millis);
    }
    let monitor = client.monitor;
    assert!(monitor.cook_under_way());
    let end = rest.last().unwrap().at_millis;
    let left = everything(&monitor, end);

    let opened = rest.first().unwrap().at_millis;
    assert_eq!(monitor.on_event_stream_opened(None, opened), Vec::new());
    for moment in &rest {
        for (entity, value) in &moment.published {
            let data = state_data(None, *entity, value.as_deref());
            let raised = monitor.on_event_stream_event("state".to_owned(), data, moment.at_millis);
            assert_eq!(raised, Vec::new(), "{entity:?}");
        }
        assert_eq!(monitor.link_signal(), None);
    }
    assert_eq!(monitor.on_event_stream_closed(end), Vec::new());
    assert_eq!(everything(&monitor, end), left);
}

#[test]
fn stream_of_another_device() {
    let second = Some("Second probe");
    let (first, _) = half_cooks();
    let mut moved = Client::new();
    moved.open_stream(None, 0);
    for moment in &first {
        moved.follow_stream(moment, None, moment.at_millis);
    }
    assert!(moved.monitor.cook_under_way());
    moved.raised.clear();

    // The second probe's cook starts once the first one's is under way.
    let opened = first.last().unwrap().at_millis;
    let mut new = Client::new();
    for client in [&mut moved, &mut new] {
        client.open_stream(second, opened);
    }
    for moment in replayed_cook() {
        let at = opened + moment.at_millis;
        for client in [&mut moved, &mut new] {
            client.follow_stream(&moment, second, at);
        }
        assert_eq!(everything(&moved.monitor, at), everything(&new.monitor, at), "at {at} ms");
    }
    assert_eq!(moved.raised, new.raised);
    assert!(
        new.raised.iter().any(|(_, event)| matches!(event, CookEvent::CookEnded { .. })),
        "the second probe's cook ends"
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

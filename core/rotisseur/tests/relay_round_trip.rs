//! The `gateway-relay` scenario "Recorded cook through a gateway", on the test clock: the recorded
//! cook replayed through a gateway, each entity it publishes passed on to a relay at the same
//! time, against the same frames given directly to the core, as the app gives them.
//!
//! The gateway publishes after each frame, at the frame's time, and on the timer of the board,
//! every second; the stream carries a keep-alive every ten seconds. Both clients take the same
//! timer, every second, for the cook events.

#![expect(
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_core::cook_events::{CookEvent, CookEvents};
use rotisseur_core::cook_progress::CookProgress;
use rotisseur_core::driver::{Driver, Session};
use rotisseur_core::gateway::{
    Action, DeviceAddress, Entities, Entity, Gateway, UNPUBLISHED_RAW, cook_state_name,
    incomplete_data_name, link_state_name,
};
use rotisseur_core::link::LinkTracker;
use rotisseur_core::model::{ChannelKind, CookState, CookStatus, Snapshot, Timestamp};
use rotisseur_core::relay::{Relay, Value};
use rotisseur_core::thermomix_sensor::{ThermomixSensor, characteristic};
use rotisseur_core::{AnyDriver, AnySession};
use rotisseur_testkit::{AdvertisementFixture, Event, Frame, Scan, at_seconds, recording};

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

/// How often ESPHome's web server sends a keep-alive on the stream.
const PING_MILLIS: u64 = 10_000;

/// How long the replay runs on the timers after the recording ends: past the time after which a
/// probe not heard during a cook counts as lost.
const AFTER_END_MILLIS: u64 = 120_000;

/// The tolerance of the spec on temperatures, in °C.
const TOLERANCE_CELSIUS: f32 = 0.005;

/// The value of `entity` among `entities` as the stream carries it: an unknown number reads null.
fn value_of(entities: &Entities, entity: Entity) -> Value<'static> {
    let number = |value: Option<f64>| value.map_or(Value::Unknown, Value::Number);
    match entity {
        Entity::CoreTemperature => number(entities.core_celsius.map(f64::from)),
        Entity::AmbientTemperature => number(entities.ambient_celsius.map(f64::from)),
        Entity::TargetTemperature => number(entities.target_celsius.map(f64::from)),
        Entity::RemainingTime => number(entities.remaining_minutes.map(f64::from)),
        Entity::Estimate => number(entities.estimate_seconds.map(f64::from)),
        Entity::ElapsedCookingTime => number(entities.elapsed_cooking_seconds.map(f64::from)),
        Entity::Battery => number(entities.battery_percent.map(f64::from)),
        Entity::ProbeSignal => number(entities.signal_dbm.map(f64::from)),
        Entity::LinkSignal => number(entities.link_signal_dbm.map(f64::from)),
        // The component publishes `unknown` while the probe has reported no cook state.
        Entity::CookState => Value::Text(
            entities.cook_state.map_or("unknown", |state| cook_state_name(state).to_str().unwrap()),
        ),
        Entity::LinkState => Value::Text(link_state_name(entities.link_state).to_str().unwrap()),
        Entity::IncompleteData => {
            Value::Text(incomplete_data_name(entities.frame_problem).to_str().unwrap())
        }
        Entity::Driver => entities.driver.map_or(Value::Unknown, Value::Text),
    }
}

/// The core given the frames directly, as the app gives them: one session per connection, the
/// link tracker, the cook progress and the cook events across them.
struct Direct {
    session: Option<AnySession>,
    kept: Snapshot,
    last: Snapshot,
    link: LinkTracker,
    progress: CookProgress,
    events: CookEvents,
    raised: Vec<(Timestamp, CookEvent)>,
}

impl Direct {
    fn new() -> Self {
        Self {
            session: None,
            kept: Snapshot::default(),
            last: Snapshot::default(),
            link: LinkTracker::new(&DRIVER),
            progress: CookProgress::new(),
            events: CookEvents::new(),
            raised: Vec::new(),
        }
    }

    fn on_frame(&mut self, frame: &Frame, at: Timestamp) {
        if self.session.is_none() {
            self.session = Some(DRIVER.open_session());
            self.kept = self.last;
            self.link.on_connected(at);
        }
        let session = self.session.as_mut().unwrap();
        let uuid = characteristic::named(&frame.characteristic).unwrap();
        let decoded = session.on_frame(uuid, &frame.value, at);
        self.link.update(session.snapshot());
        if decoded.is_ok()
            && let Some(status) = session.snapshot().cook
        {
            self.progress.update(&status, at);
        }
        self.last = self.kept.laid_over(session.snapshot());
        // As the monitor does: the cook events take what the session decoded.
        if decoded.is_ok() {
            let raised = self.events.on_snapshot(session.snapshot(), at, &self.link);
            self.raised.extend(raised.map(|event| (at, event)));
        }
    }

    fn on_disconnected(&mut self, at: Timestamp) {
        let mut session = self.session.take().unwrap();
        self.link.on_disconnected(session.on_disconnected(at));
        self.last = self.kept.laid_over(session.snapshot());
    }

    fn tick(&mut self, at: Timestamp) {
        let raised = self.events.tick(at, &self.link);
        self.raised.extend(raised.map(|event| (at, event)));
    }
}

/// A client of the gateway's stream: the relay, the cook progress and the cook events, which it
/// feeds after each event.
struct Relayed {
    relay: Relay,
    progress: CookProgress,
    events: CookEvents,
    raised: Vec<(Timestamp, CookEvent)>,
}

impl Relayed {
    fn new() -> Self {
        Self {
            relay: Relay::new(),
            progress: CookProgress::new(),
            events: CookEvents::new(),
            raised: Vec::new(),
        }
    }

    fn on_entity(&mut self, entity: Entity, value: Value<'_>, at: Timestamp) {
        self.relay.on_entity(entity, value, at);
        let snapshot = self.relay.snapshot();
        if let Some(status) = snapshot.cook {
            self.progress.update(&status, at);
        }
        let raised = self.events.on_snapshot(&snapshot, at, self.relay.link_tracker());
        self.raised.extend(raised.map(|event| (at, event)));
    }

    fn on_ping(&mut self, at: Timestamp) {
        self.relay.on_other_event(at);
    }

    fn tick(&mut self, at: Timestamp) {
        let raised = self.events.tick(at, self.relay.link_tracker());
        self.raised.extend(raised.map(|event| (at, event)));
    }
}

/// Publishes what changed at `at`, in the component's order, to `relayed`.
fn publish(gateway: &mut Gateway, relayed: &mut Relayed, at: Timestamp) {
    let (entities, changed) = gateway.publish(at);
    for entity in PUBLISH_ORDER.into_iter().filter(|entity| changed.contains(*entity)) {
        relayed.on_entity(entity, value_of(&entities, entity), at);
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

fn assert_close(relayed: Option<f32>, direct: Option<f32>, what: &str) {
    match (relayed, direct) {
        (Some(relayed), Some(direct)) => assert!(
            (relayed - direct).abs() <= TOLERANCE_CELSIUS,
            "{what}: {relayed} °C relayed, {direct} °C direct"
        ),
        _ => assert_eq!(relayed.is_some(), direct.is_some(), "{what}: one side has none"),
    }
}

fn assert_same_values(relayed: &Relayed, direct: &Direct, at: Timestamp) {
    let t = at.millis();
    let (got, want) = (relayed.relay.snapshot(), direct.last);
    assert_eq!(got.cook, published(want.cook), "cook at {t} ms");
    assert_eq!(got.battery_percent, want.battery_percent, "battery at {t} ms");
    assert_eq!(got.signal_dbm, want.signal_dbm, "signal at {t} ms");
    for kind in [ChannelKind::Core, ChannelKind::Ambient] {
        let celsius = |snapshot: &Snapshot| snapshot.channels.get(kind).map(|c| c.celsius);
        assert_close(celsius(&got), celsius(&want), &format!("{kind:?} at {t} ms"));
    }
    assert_eq!(
        relayed.progress.remaining_time(at),
        direct.progress.remaining_time(at),
        "remaining time at {t} ms"
    );
    // The core temperature a cook started from, which its summary will compare the peak with.
    assert_close(
        relayed.events.start_core_celsius(),
        direct.events.start_core_celsius(),
        &format!("start core at {t} ms"),
    );
}

/// One instant of the replay: a line of the recording, or the timer, which runs after the lines
/// of its instant.
enum Step<'a> {
    Recorded(&'a Event),
    Timer,
}

#[test]
fn recorded_cook_through_a_gateway() {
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
    let mut direct = Direct::new();
    let mut relayed = Relayed::new();
    relayed.relay.on_stream_opened();

    for (at, step) in steps {
        match step {
            Step::Recorded(Event::Frame(frame)) => {
                if direct.session.is_none() {
                    let action = charger.with(Scan::Passive, |advertisement| {
                        gateway.on_advertisement(FIRST, advertisement)
                    });
                    assert_eq!(action, Action::Connect(FIRST));
                    gateway.on_connected(at);
                }
                direct.on_frame(frame, at);
                let uuid = characteristic::named(&frame.characteristic).unwrap();
                // A rejected frame changes nothing the gateway publishes but its frame problem.
                let _ = gateway.on_frame(uuid, &frame.value, at);
            }
            Step::Recorded(Event::Disconnected { .. }) => {
                direct.on_disconnected(at);
                gateway.on_disconnected(at);
            }
            Step::Timer => {
                // The recording has no silence long enough for the gateway to drop the link.
                assert_eq!(gateway.poll(at), Action::None, "at {} ms", at.millis());
                if at.millis().is_multiple_of(PING_MILLIS) {
                    relayed.on_ping(at);
                }
            }
        }
        publish(&mut gateway, &mut relayed, at);
        if matches!(step, Step::Timer) {
            direct.tick(at);
            relayed.tick(at);
        }
        assert_same_values(&relayed, &direct, at);
    }

    assert_same_events(&relayed.raised, &direct.raised);
    assert!(
        direct.raised.iter().any(|(_, event)| matches!(event, CookEvent::CookEnded(_))),
        "the recorded cook ends"
    );
}

fn assert_same_events(relayed: &[(Timestamp, CookEvent)], direct: &[(Timestamp, CookEvent)]) {
    let names = |raised: &[(Timestamp, CookEvent)]| -> Vec<String> {
        raised.iter().map(|(at, event)| format!("{event:?} at {} ms", at.millis())).collect()
    };
    assert_eq!(relayed.len(), direct.len(), "{:#?}\n{:#?}", names(relayed), names(direct));
    for ((relayed_at, relayed), (direct_at, direct)) in relayed.iter().zip(direct) {
        let what = format!("{direct:?} at {} ms", direct_at.millis());
        assert_eq!(relayed_at, direct_at, "{what}");
        match (relayed, direct) {
            (CookEvent::CookEnded(relayed), CookEvent::CookEnded(direct)) => {
                assert_close(relayed.target_celsius, direct.target_celsius, &what);
                assert_eq!(relayed.target_reached, direct.target_reached, "{what}");
                assert_eq!(relayed.time_to_target_seconds, direct.time_to_target_seconds, "{what}");
                assert_close(relayed.peak_core_celsius, direct.peak_core_celsius, &what);
            }
            _ => assert_eq!(relayed, direct, "{what}"),
        }
    }
}

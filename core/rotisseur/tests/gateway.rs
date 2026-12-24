//! The `gateway-component` and `gateway-home-assistant` scenarios that run on the test clock: one
//! test per scenario, fed with the recorded advertisements and frames, from synthetic device
//! addresses, and frames cut short from them. Coexistence with a Bluetooth proxy, the example's
//! audit and the entity names are checked on the ESPHome build.

#![expect(
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_core::AnyDriver;
use rotisseur_core::cook_progress::{CookProgress, RemainingTime};
use rotisseur_core::driver::{Driver, GattOperation, Session};
use rotisseur_core::gateway::{
    Action, DeviceAddress, Entities, Entity, Gateway, Publisher, cook_state_name,
    incomplete_data_name, link_state_name,
};
use rotisseur_core::link::{LinkState, LinkTracker};
use rotisseur_core::model::{ChannelKind, CookState, CookStatus, Snapshot, Timestamp};
use rotisseur_core::thermomix_sensor::{ThermomixSensor, characteristic};
use rotisseur_testkit::{
    AdvertisementFixture, Event, Frame, Scan, at_seconds, frames, recording, recording_fixtures,
};

const PROBE: &str = "thermomix-sensor";
const DESK: &str = "2026-12-16-desk.jsonl";
const COOK: &str = "2026-12-16-tm7-cook.jsonl";

/// Synthetic addresses, locally administered: no device's.
const FIRST: DeviceAddress = DeviceAddress::new(0x02_00_00_00_00_01);
const SECOND: DeviceAddress = DeviceAddress::new(0x02_00_00_00_00_02);

/// The time each scenario names T.
const T: Timestamp = Timestamp::from_millis(100_000);

const DRIVER: AnyDriver = AnyDriver::ThermomixSensor(ThermomixSensor);

fn threshold() -> u64 {
    DRIVER.silent_after_millis()
}

fn charger() -> AdvertisementFixture {
    AdvertisementFixture::read(PROBE, "advertisement-charger.json")
}

fn unrelated() -> AdvertisementFixture {
    AdvertisementFixture::read(PROBE, "advertisement-unrelated.json")
}

/// Hands `gateway` what `scan` receives of `fixture`, from `address`.
fn advertise(
    gateway: &mut Gateway,
    address: DeviceAddress,
    fixture: &AdvertisementFixture,
    scan: Scan,
) -> Action {
    fixture.with(scan, |advertisement| gateway.on_advertisement(address, advertisement))
}

/// Hands `gateway` the charger's advertising packet alone, from `address`.
fn advertise_charger(gateway: &mut Gateway, address: DeviceAddress) -> Action {
    advertise(gateway, address, &charger(), Scan::Passive)
}

/// Connects `gateway` to the charger at `address` at `at`, and runs every connection step.
fn connect(gateway: &mut Gateway, address: DeviceAddress, at: Timestamp) -> Vec<GattOperation> {
    assert_eq!(advertise_charger(gateway, address), Action::Connect(address));
    gateway.on_connected(at);
    let steps: Vec<_> = core::iter::from_fn(|| gateway.next_step()).collect();
    assert_eq!(steps, DRIVER.connection_script());
    steps
}

fn receive(gateway: &mut Gateway, frame: &Frame, at: Timestamp) {
    let uuid = characteristic::named(&frame.characteristic).unwrap();
    gateway.on_frame(uuid, &frame.value, at).unwrap();
}

/// The desk session's first frame that brings readings measured by the probe.
fn readings() -> Frame {
    frames(PROBE, DESK, "EstimatorCookStatus")
        .into_iter()
        .find(|frame| {
            let mut session = ThermomixSensor.open_session();
            let uuid = characteristic::named(&frame.characteristic).unwrap();
            session.on_frame(uuid, &frame.value, frame.at()).unwrap();
            session.snapshot().channels.iter().any(|channel| channel.measured_by_probe)
        })
        .unwrap()
}

// Same values as the app

/// What a client of the core reads for a recording, built from the core's parts directly: one
/// session per connection, the link tracker and the cook progress across them.
struct Reference {
    session: Option<rotisseur_core::AnySession>,
    kept: Snapshot,
    last: Snapshot,
    link: LinkTracker,
    progress: CookProgress,
}

#[test]
fn fixture_suite_through_the_gateway() {
    // The other probes' recordings go through their own driver, which the gateway does not open.
    for (probe, file) in recording_fixtures().into_iter().filter(|(probe, _)| probe == PROBE) {
        let mut gateway = Gateway::new(DRIVER, None);
        let mut reference = Reference {
            session: None,
            kept: Snapshot::default(),
            last: Snapshot::default(),
            link: LinkTracker::new(&DRIVER),
            progress: CookProgress::new(),
        };
        for event in recording(&probe, &file) {
            let at = match &event {
                Event::Frame(frame) => frame.at(),
                Event::Disconnected { t } => at_seconds(*t),
            };
            match &event {
                Event::Frame(frame) => {
                    if reference.session.is_none() {
                        reference.session = Some(DRIVER.open_session());
                        reference.kept = reference.last;
                        reference.link.on_connected(at);
                        assert_eq!(advertise_charger(&mut gateway, FIRST), Action::Connect(FIRST));
                        gateway.on_connected(at);
                    }
                    let uuid = characteristic::named(&frame.characteristic).unwrap();
                    let session = reference.session.as_mut().unwrap();
                    let expected = session.on_frame(uuid, &frame.value, at);
                    reference.link.update(session.snapshot());
                    if expected.is_ok()
                        && let Some(status) = session.snapshot().cook
                    {
                        reference.progress.update(&status, at);
                    }
                    reference.last = reference.kept.laid_over(session.snapshot());
                    assert_eq!(gateway.on_frame(uuid, &frame.value, at), expected, "{file}");
                }
                Event::Disconnected { .. } => {
                    let mut session = reference.session.take().unwrap();
                    reference.link.on_disconnected(session.on_disconnected(at));
                    reference.last = reference.kept.laid_over(session.snapshot());
                    gateway.on_disconnected(at);
                }
            }
            let t = at.millis();
            assert_eq!(*gateway.snapshot(), reference.last, "{file} at {t} ms");
            assert_eq!(gateway.link_state(at), reference.link.state(at), "{file} at {t} ms");
            assert_eq!(
                gateway.remaining_time(at),
                reference.progress.remaining_time(at),
                "{file} at {t} ms"
            );
            let expected = Entities::new(
                &reference.last,
                reference.progress.remaining_time(at),
                reference.link.state(at),
            );
            assert_eq!(gateway.entities(at), expected, "{file} at {t} ms");
        }
    }
}

// Monitors the claimed device from passive scans

#[test]
fn advertising_packet_alone() {
    let mut gateway = Gateway::new(DRIVER, None);
    assert_eq!(advertise_charger(&mut gateway, FIRST), Action::Connect(FIRST));
    assert_eq!(gateway.monitored(), Some(FIRST));
}

#[test]
fn unrelated_devices() {
    for scan in Scan::ALL {
        let mut gateway = Gateway::new(DRIVER, None);
        assert_eq!(advertise(&mut gateway, FIRST, &unrelated(), scan), Action::None, "{scan:?}");
        assert_eq!(gateway.monitored(), None);
    }
}

#[test]
fn first_claimed_device_kept() {
    let mut gateway = Gateway::new(DRIVER, None);
    assert_eq!(advertise_charger(&mut gateway, FIRST), Action::Connect(FIRST));
    gateway.on_connect_failed();
    // Between two attempts to the first device, the second one is not taken either.
    assert_eq!(advertise_charger(&mut gateway, SECOND), Action::None);
    assert_eq!(advertise_charger(&mut gateway, FIRST), Action::Connect(FIRST));
    gateway.on_connected(T);
    gateway.on_disconnected(T.plus_millis(1_000));
    assert_eq!(advertise_charger(&mut gateway, SECOND), Action::None);
    assert_eq!(gateway.monitored(), Some(FIRST));
}

// Configured address

#[test]
fn two_chargers_in_reach() {
    let mut gateway = Gateway::new(DRIVER, Some(FIRST));
    assert_eq!(advertise_charger(&mut gateway, SECOND), Action::None);
    assert_eq!(gateway.monitored(), None);
    assert_eq!(advertise_charger(&mut gateway, FIRST), Action::Connect(FIRST));
    assert_eq!(gateway.monitored(), Some(FIRST));
}

// Read-only link

#[test]
fn connection_audit() {
    let mut gateway = Gateway::new(DRIVER, None);
    assert_eq!(gateway.next_step(), None, "no step before a connection");
    assert_eq!(advertise_charger(&mut gateway, FIRST), Action::Connect(FIRST));
    assert_eq!(gateway.next_step(), None, "no step before the connection opens");
    let steps = connect_after_advertisement(&mut gateway, T);
    assert_ne!(steps, [] as [GattOperation; 0]);
    for step in steps {
        // Exhaustive: a new kind of step, such as a bond, would stop this test from compiling.
        let writes = match step {
            GattOperation::Read(_) | GattOperation::Subscribe(_) => false,
            GattOperation::Write(..) => true,
        };
        assert!(!writes, "the Thermomix Sensor's connection writes nothing: {step:?}");
    }
    assert_eq!(gateway.next_step(), None, "each step is given once");
    // A new connection runs the steps again.
    gateway.on_disconnected(T.plus_millis(1_000));
    assert_eq!(gateway.next_step(), None, "no step once the connection ended");
    connect(&mut gateway, FIRST, T.plus_millis(2_000));
}

/// Opens the connection already asked for at `at`, and runs every connection step.
fn connect_after_advertisement(gateway: &mut Gateway, at: Timestamp) -> Vec<GattOperation> {
    gateway.on_connected(at);
    core::iter::from_fn(|| gateway.next_step()).collect()
}

// Link kept open

#[test]
fn connection_lost_mid_cook() {
    let mut gateway = Gateway::new(DRIVER, None);
    connect(&mut gateway, FIRST, Timestamp::from_millis(1_000));
    receive(&mut gateway, &readings(), Timestamp::from_millis(2_000));
    gateway.on_disconnected(Timestamp::from_millis(4_000));
    assert_eq!(gateway.link_state(Timestamp::from_millis(4_000)), LinkState::Lost);

    connect(&mut gateway, FIRST, Timestamp::from_millis(95_000));
    assert_eq!(gateway.link_state(Timestamp::from_millis(95_000)), LinkState::Lost);
    receive(&mut gateway, &readings(), T);
    assert_eq!(gateway.link_state(T), LinkState::Connected);
}

#[test]
fn values_kept_across_a_reconnection() {
    let mut gateway = Gateway::new(DRIVER, None);
    connect(&mut gateway, FIRST, Timestamp::from_millis(1_000));
    receive(&mut gateway, &readings(), Timestamp::from_millis(2_000));
    let before = *gateway.snapshot();
    assert!(before.channels.get(ChannelKind::Core).is_some());
    gateway.on_disconnected(Timestamp::from_millis(4_000));
    assert_eq!(*gateway.snapshot(), before);

    // The connection script reads the charger's battery before the temperatures come.
    connect(&mut gateway, FIRST, Timestamp::from_millis(95_000));
    let battery = frames(PROBE, DESK, "M+Battery").into_iter().next().unwrap();
    receive(&mut gateway, &battery, T);
    assert_eq!(
        gateway.snapshot().channels.get(ChannelKind::Core),
        before.channels.get(ChannelKind::Core)
    );
    let damaged = gateway.on_frame(characteristic::named("ProbeTemp").unwrap(), &[0], T);
    assert!(damaged.is_err());
    assert_eq!(
        gateway.snapshot().channels.get(ChannelKind::Core),
        before.channels.get(ChannelKind::Core)
    );
}

#[test]
fn charger_already_serving_two_clients() {
    let mut gateway = Gateway::new(DRIVER, None);
    for attempt in 0..3_u64 {
        let at = T.plus_millis(attempt * 1_000);
        assert_eq!(advertise_charger(&mut gateway, FIRST), Action::Connect(FIRST));
        // While the attempt is under way, packets bring no second one.
        assert_eq!(advertise_charger(&mut gateway, FIRST), Action::None);
        gateway.on_connect_failed();
        assert_eq!(gateway.poll(at), Action::None);
        assert_eq!(gateway.link_state(at), LinkState::Waiting);
    }
}

#[test]
fn attempt_ended_as_a_disconnection() {
    // Some stacks report a failed attempt as a disconnection: the link state does not change.
    let mut gateway = Gateway::new(DRIVER, None);
    assert_eq!(advertise_charger(&mut gateway, FIRST), Action::Connect(FIRST));
    gateway.on_disconnected(T);
    assert_eq!(gateway.link_state(T), LinkState::Waiting);
    assert_eq!(advertise_charger(&mut gateway, FIRST), Action::Connect(FIRST));
}

// Silent connection dropped

#[test]
fn half_open_link() {
    let mut gateway = Gateway::new(DRIVER, None);
    connect(&mut gateway, FIRST, Timestamp::from_millis(1_000));
    receive(&mut gateway, &readings(), T);
    assert_eq!(gateway.poll(T.plus_millis(threshold() - 1)), Action::None);
    assert_eq!(gateway.poll(T.plus_millis(threshold())), Action::Drop);
    assert_eq!(gateway.poll(T.plus_millis(threshold() + 1_000)), Action::None, "asked once");
    // Until the connection has ended, packets bring no new attempt.
    assert_eq!(advertise_charger(&mut gateway, FIRST), Action::None);
    gateway.on_disconnected(T.plus_millis(threshold() + 2_000));
    assert_eq!(gateway.link_state(T.plus_millis(threshold() + 2_000)), LinkState::Lost);
    connect(&mut gateway, FIRST, T.plus_millis(threshold() + 3_000));
}

#[test]
fn connection_that_never_brings_readings_is_dropped() {
    let mut gateway = Gateway::new(DRIVER, None);
    connect(&mut gateway, FIRST, T);
    assert_eq!(gateway.poll(T.plus_millis(threshold() - 1)), Action::None);
    assert_eq!(gateway.poll(T.plus_millis(threshold())), Action::Drop);
}

#[test]
fn nothing_to_drop_between_connections() {
    let mut gateway = Gateway::new(DRIVER, None);
    assert_eq!(gateway.poll(T), Action::None);
    connect(&mut gateway, FIRST, Timestamp::from_millis(1_000));
    receive(&mut gateway, &readings(), Timestamp::from_millis(2_000));
    gateway.on_disconnected(Timestamp::from_millis(3_000));
    assert_eq!(gateway.poll(T.plus_millis(10 * threshold())), Action::None);
}

// Device addresses

#[test]
fn address_keeps_48_bits() {
    assert_eq!(DeviceAddress::new(0xFFFF_0200_0000_0001), FIRST);
    assert_eq!(FIRST.bits(), 0x02_00_00_00_00_01);
}

// Home Assistant entities

/// Replays the recording `file` through a gateway that monitors the charger at `FIRST`, and calls
/// `check` after each event with the gateway and the event's time.
fn replay(file: &str, mut check: impl FnMut(&mut Gateway, Timestamp)) {
    let mut gateway = Gateway::new(DRIVER, None);
    let mut open = false;
    for event in recording(PROBE, file) {
        match &event {
            Event::Frame(frame) => {
                if !open {
                    assert_eq!(advertise_charger(&mut gateway, FIRST), Action::Connect(FIRST));
                    gateway.on_connected(frame.at());
                    open = true;
                }
                let uuid = characteristic::named(&frame.characteristic).unwrap();
                // A frame the driver rejects leaves the values as they were.
                let _ = gateway.on_frame(uuid, &frame.value, frame.at());
                check(&mut gateway, frame.at());
            }
            Event::Disconnected { t } => {
                gateway.on_disconnected(at_seconds(*t));
                open = false;
                check(&mut gateway, at_seconds(*t));
            }
        }
    }
}

#[test]
fn recorded_cook() {
    replay(COOK, |gateway, at| {
        let snapshot = *gateway.snapshot();
        let entities = gateway.entities(at);
        let celsius = |kind| snapshot.channels.get(kind).map(|channel| channel.celsius);
        let t = at.millis();
        assert_eq!(entities.core_celsius, celsius(ChannelKind::Core), "at {t} ms");
        assert_eq!(entities.ambient_celsius, celsius(ChannelKind::Ambient), "at {t} ms");
        assert_eq!(entities.target_celsius, snapshot.cook.and_then(|cook| cook.target_celsius));
        assert_eq!(entities.cook_state, snapshot.cook.map(|cook| cook.state), "at {t} ms");
    });
}

#[test]
fn before_any_target() {
    let mut heard = false;
    replay(DESK, |gateway, at| {
        let entities = gateway.entities(at);
        heard |= entities.cook_state.is_some();
        assert_eq!(entities.target_celsius, None, "at {} ms", at.millis());
        assert_eq!(entities.remaining_minutes, None, "at {} ms", at.millis());
    });
    assert!(heard, "the desk session reports a cook state");
}

#[test]
fn before_the_first_readings() {
    let mut gateway = Gateway::new(DRIVER, None);
    let entities = gateway.entities(T);
    assert_eq!(entities.core_celsius, None);
    assert_eq!(entities.ambient_celsius, None);
    assert_eq!(entities.target_celsius, None);
    assert_eq!(entities.link_state, LinkState::Waiting);
    // The first publication still sends the link state, so that Home Assistant reads waiting,
    // and incomplete data, so that it reads none.
    let (_, changed) = gateway.publish(T);
    assert_eq!(changed.bits(), Entity::LinkState.bit() | Entity::IncompleteData.bit());
}

fn cooking(remaining_seconds: Option<u32>) -> CookStatus {
    CookStatus {
        state: CookState::Cooking,
        target_celsius: Some(65.0),
        remaining_seconds,
        elapsed_cooking_seconds: Some(600),
    }
}

fn shown(progress: &CookProgress, at: Timestamp) -> Entities {
    Entities::new(&Snapshot::default(), progress.remaining_time(at), LinkState::Connected)
}

#[test]
fn countdown_between_estimates() {
    // Two estimates 32 s apart that agree settle the display: precise 10 min 00 s at T.
    let mut progress = CookProgress::new();
    progress.update(&cooking(Some(600 + 64)), Timestamp::from_millis(T.millis() - 64_000));
    progress.update(&cooking(Some(600 + 32)), Timestamp::from_millis(T.millis() - 32_000));
    assert!(matches!(
        progress.remaining_time(T),
        RemainingTime::Precise { remaining_seconds: 600, .. }
    ));
    let mut publisher = Publisher::new();
    let mut minutes = Vec::new();
    for at in [T, T.plus_millis(30_000), T.plus_millis(60_000)] {
        let entities = shown(&progress, at);
        if publisher.publish(&entities).contains(Entity::RemainingTime) {
            minutes.push(entities.remaining_minutes);
        }
        if at == T.plus_millis(30_000) {
            assert_eq!(entities.remaining_minutes, Some(10));
        }
    }
    assert_eq!(minutes, [Some(10), Some(9)], "published twice");
}

#[test]
fn approximate_while_estimates_settle() {
    let mut progress = CookProgress::new();
    progress.update(&cooking(Some(15 * 60)), T);
    assert_eq!(progress.remaining_time(T), RemainingTime::Approximate { minutes: 15 });
    assert_eq!(shown(&progress, T).remaining_minutes, Some(15));
}

#[test]
fn estimating() {
    let mut progress = CookProgress::new();
    progress.update(&cooking(None), T);
    assert!(matches!(progress.remaining_time(T), RemainingTime::Estimating { .. }));
    assert_eq!(shown(&progress, T).remaining_minutes, None);
}

#[test]
fn done_reads_zero() {
    let mut progress = CookProgress::new();
    progress.update(&CookStatus { state: CookState::TargetReached, ..cooking(None) }, T);
    assert_eq!(progress.remaining_time(T), RemainingTime::Done);
    assert_eq!(shown(&progress, T).remaining_minutes, Some(0));
}

#[test]
fn probe_docked() {
    let mut reported = false;
    replay(DESK, |gateway, at| {
        reported |= gateway.snapshot().docked == Some(true);
        let link = gateway.entities(at).link_state;
        assert_ne!(link, LinkState::Lost, "at {} ms", at.millis());
        if reported {
            assert_eq!(link, LinkState::Docked, "at {} ms", at.millis());
        }
    });
    assert!(reported, "the desk session ends with the probe docked");
}

#[test]
fn publishes_what_changed_only() {
    let mut gateway = Gateway::new(DRIVER, None);
    connect(&mut gateway, FIRST, T);
    receive(&mut gateway, &readings(), T);
    let (_, first) = gateway.publish(T);
    assert!(first.contains(Entity::CoreTemperature));
    assert!(first.contains(Entity::LinkState));
    assert!(gateway.publish(T.plus_millis(1_000)).1.is_empty(), "nothing new to publish");
}

#[test]
fn state_names() {
    let cook = [
        CookState::Idle,
        CookState::TargetSet,
        CookState::Cooking,
        CookState::TargetReached,
        CookState::Resting,
        CookState::Ended,
        CookState::Unknown { raw: 0 },
    ]
    .map(|state| cook_state_name(state).to_str().unwrap());
    assert_eq!(
        cook,
        ["idle", "target_set", "cooking", "target_reached", "resting", "ended", "unrecognized"]
    );
    let link = [
        LinkState::Waiting,
        LinkState::Connected,
        LinkState::Silent { since: T },
        LinkState::Lost,
        LinkState::Docked,
        LinkState::LoginRefused,
    ]
    .map(|state| link_state_name(state).to_str().unwrap());
    assert_eq!(link, ["waiting", "connected", "silent", "lost", "docked", "login_refused"]);
}

// Incomplete data

/// The desk session's cook status frames, cut short to the 20 bytes a link with the default MTU
/// delivers.
fn cut_status_frames() -> Vec<Frame> {
    frames(PROBE, DESK, "EstimatorCookStatus")
        .into_iter()
        .map(|mut frame| {
            frame.value.truncate(20);
            frame
        })
        .collect()
}

/// Hands `gateway` `frame` at `at`, which it rejects.
fn reject(gateway: &mut Gateway, frame: &Frame, at: Timestamp) {
    let uuid = characteristic::named(&frame.characteristic).unwrap();
    assert!(gateway.on_frame(uuid, &frame.value, at).is_err());
}

/// The incomplete data entity's value in `entities`.
fn incomplete_data(entities: &Entities) -> &'static str {
    incomplete_data_name(entities.frame_problem).to_str().unwrap()
}

#[test]
fn cut_status_frames_through_the_gateway() {
    let mut gateway = Gateway::new(DRIVER, None);
    connect(&mut gateway, FIRST, T);
    let mut published = Vec::new();
    for (index, frame) in cut_status_frames().iter().take(4).enumerate() {
        let at = T.plus_millis(1_000 * (index as u64 + 1));
        reject(&mut gateway, frame, at);
        let (entities, changed) = gateway.publish(at);
        if changed.contains(Entity::IncompleteData) {
            published.push(incomplete_data(&entities));
        }
    }
    assert_eq!(published, ["none", "F1 · status"], "published once, at the third frame");
    assert_eq!(gateway.frame_problem().unwrap().to_string(), "F1 · status · 4");

    let whole = frames(PROBE, DESK, "EstimatorCookStatus").swap_remove(0);
    receive(&mut gateway, &whole, T.plus_millis(5_000));
    let (entities, changed) = gateway.publish(T.plus_millis(5_000));
    assert!(changed.contains(Entity::IncompleteData));
    assert_eq!(incomplete_data(&entities), "none");
}

#[test]
fn frames_while_not_connected() {
    let mut gateway = Gateway::new(DRIVER, None);
    connect(&mut gateway, FIRST, T);
    for frame in cut_status_frames().iter().take(3) {
        reject(&mut gateway, frame, T);
    }
    gateway.on_disconnected(T.plus_millis(1_000));
    let whole = frames(PROBE, DESK, "EstimatorCookStatus").swap_remove(0);
    receive(&mut gateway, &whole, T.plus_millis(2_000));
    assert_eq!(incomplete_data(&gateway.entities(T.plus_millis(2_000))), "F1 · status");
}

#[test]
fn incomplete_data_before_any_frame() {
    let gateway = Gateway::new(DRIVER, None);
    assert_eq!(gateway.frame_problem(), None);
    assert_eq!(incomplete_data(&gateway.entities(T)), "none");
}

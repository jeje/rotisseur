//! The `gateway-component` and `gateway-home-assistant` scenarios that run on the test clock: one
//! test per scenario, fed with the recorded advertisements and frames, from synthetic device
//! addresses, and frames cut short from them. Coexistence with a Bluetooth proxy and the example's
//! audit are checked on the ESPHome build; the entity names, here against the README's table and
//! there against the package and the example.

#![expect(
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_core::AnyDriver;
use rotisseur_core::cook_progress::{CookProgress, RemainingTime};
use rotisseur_core::driver::{Driver, GattOperation, Session};
use rotisseur_core::driver::{FrameContent, FrameError};
use rotisseur_core::frame_problems::FrameProblem;
use rotisseur_core::gateway::{
    Action, Changed, DeviceAddress, Entities, Entity, Gateway, Publisher, SIGNAL_INTERVAL_MILLIS,
    UNPUBLISHED_RAW, cook_state_from_name, cook_state_name, incomplete_data_from_name,
    incomplete_data_name, link_state_from_name, link_state_name,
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
            )
            .with_driver(Some(PROBE));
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
    // incomplete data, so that it reads none, and the driver, which the gateway knows from the
    // start.
    let (entities, changed) = gateway.publish(T);
    assert_eq!(
        changed.bits(),
        Entity::LinkState.bit() | Entity::IncompleteData.bit() | Entity::Driver.bit()
    );
    assert_eq!(entities.driver, Some(PROBE));
    for value in [entities.estimate_seconds, entities.elapsed_cooking_seconds] {
        assert_eq!(value, None);
    }
    assert_eq!(entities.battery_percent, None);
    assert_eq!(entities.signal_dbm, None);
}

/// The raw values the recorded cook's entities read at `at`, as the snapshot gives them.
#[derive(Debug, Clone, Copy, PartialEq)]
struct Raw {
    estimate_seconds: Option<u32>,
    elapsed_cooking_seconds: Option<u32>,
    battery_percent: Option<u8>,
    signal_dbm: Option<i8>,
}

impl Raw {
    fn of(snapshot: &Snapshot) -> Self {
        Self {
            estimate_seconds: snapshot.cook.and_then(|cook| cook.remaining_seconds),
            elapsed_cooking_seconds: snapshot.cook.and_then(|cook| cook.elapsed_cooking_seconds),
            battery_percent: snapshot.battery_percent,
            signal_dbm: snapshot.signal_dbm,
        }
    }

    fn read(entities: &Entities) -> Self {
        Self {
            estimate_seconds: entities.estimate_seconds,
            elapsed_cooking_seconds: entities.elapsed_cooking_seconds,
            battery_percent: entities.battery_percent,
            signal_dbm: entities.signal_dbm,
        }
    }

    /// The entities among the four whose value differs from `earlier`'s.
    fn changed_since(self, earlier: Self) -> [(Entity, bool); 4] {
        [
            (Entity::Estimate, self.estimate_seconds != earlier.estimate_seconds),
            (
                Entity::ElapsedCookingTime,
                self.elapsed_cooking_seconds != earlier.elapsed_cooking_seconds,
            ),
            (Entity::Battery, self.battery_percent != earlier.battery_percent),
            (Entity::ProbeSignal, self.signal_dbm != earlier.signal_dbm),
        ]
    }
}

const NOTHING: Raw = Raw {
    estimate_seconds: None,
    elapsed_cooking_seconds: None,
    battery_percent: None,
    signal_dbm: None,
};

#[test]
fn raw_values_of_the_recorded_cook() {
    let mut last = NOTHING;
    let mut publications = [0_usize; 4];
    let mut drivers = 0;
    let mut longest = 0;
    replay(COOK, |gateway, at| {
        let t = at.millis();
        let expected = Raw::of(gateway.snapshot());
        longest = longest.max(expected.elapsed_cooking_seconds.unwrap_or(0));
        let (entities, changed) = gateway.publish(at);
        assert_eq!(Raw::read(&entities), expected, "at {t} ms");
        assert_eq!(entities.driver, Some(PROBE), "at {t} ms");
        for ((entity, differs), count) in
            expected.changed_since(last).into_iter().zip(&mut publications)
        {
            assert_eq!(changed.contains(entity), differs, "{entity:?} at {t} ms");
            *count += usize::from(differs);
        }
        drivers += usize::from(changed.contains(Entity::Driver));
        last = expected;
    });
    assert_eq!(drivers, 1, "the driver is published once, at the first publication");
    let [estimate, elapsed, battery, signal] = publications;
    for (count, entity) in [
        (estimate, Entity::Estimate),
        (elapsed, Entity::ElapsedCookingTime),
        (signal, Entity::ProbeSignal),
    ] {
        assert!(count > 0, "{entity:?}: the recorded cook gives it");
    }
    // The Thermomix Sensor driver withholds the battery while its scale is a hypothesis, so the
    // entity reads unknown and is never published.
    assert_eq!((battery, last.battery_percent), (0, None));
    assert!(longest > 60, "elapsed cooking time is in seconds, raw");
}

#[test]
fn battery_is_published_when_its_level_changes() {
    let at = |percent| {
        let snapshot = Snapshot { battery_percent: percent, ..Snapshot::default() };
        Entities::new(&snapshot, RemainingTime::Inactive, LinkState::Connected)
    };
    let (unknown, full, lower) = (at(None), at(Some(80)), at(Some(70)));
    assert_eq!(full.battery_percent, Some(80));
    assert!(full.changed_since(&unknown).contains(Entity::Battery));
    assert!(lower.changed_since(&full).contains(Entity::Battery));
    assert!(!lower.changed_since(&lower).contains(Entity::Battery));
}

#[test]
fn link_signal_is_read_while_connected() {
    let mut gateway = Gateway::new(DRIVER, None);
    assert!(!gateway.signal_due(T), "no connection to read");
    gateway.on_signal(-60);
    assert_eq!(gateway.link_signal(), None, "a reading without a connection is ignored");
    connect(&mut gateway, FIRST, T);
    assert!(gateway.signal_due(T), "read once the connection opens");
    assert!(!gateway.signal_due(T.plus_millis(SIGNAL_INTERVAL_MILLIS - 1)));
    assert!(gateway.signal_due(T.plus_millis(SIGNAL_INTERVAL_MILLIS)));
    gateway.on_signal(-60);
    let (entities, changed) = gateway.publish(T.plus_millis(SIGNAL_INTERVAL_MILLIS));
    assert_eq!(entities.link_signal_dbm, Some(-60));
    assert!(changed.contains(Entity::LinkSignal));
    gateway.on_signal(127);
    assert_eq!(gateway.link_signal(), None, "127 means not available");
    gateway.on_signal(-71);
    gateway.on_disconnected(T.plus_millis(6_000));
    let (entities, changed) = gateway.publish(T.plus_millis(6_000));
    assert_eq!(entities.link_signal_dbm, None, "unknown once the connection has ended");
    assert!(changed.contains(Entity::LinkSignal));
    assert!(!gateway.signal_due(T.plus_millis(20_000)));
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

#[test]
fn state_names_read_back() {
    for state in [
        CookState::Idle,
        CookState::TargetSet,
        CookState::Cooking,
        CookState::TargetReached,
        CookState::Resting,
        CookState::Ended,
    ] {
        let name = cook_state_name(state).to_str().unwrap();
        assert_eq!(cook_state_from_name(name), Some(state), "{name}");
    }
    assert_eq!(
        cook_state_from_name("unrecognized"),
        Some(CookState::Unknown { raw: UNPUBLISHED_RAW })
    );
    for state in [
        LinkState::Waiting,
        LinkState::Connected,
        LinkState::Silent { since: T },
        LinkState::Lost,
        LinkState::Docked,
    ] {
        let name = link_state_name(state).to_str().unwrap();
        assert_eq!(link_state_from_name(name, T), Some(state), "{name}");
    }
    let errors = [FrameError::WrongLength { expected: 20, actual: 3 }, FrameError::BadChecksum];
    let contents = [
        FrameContent::Temperatures,
        FrameContent::CookStatus,
        FrameContent::CookSetup,
        FrameContent::Battery,
    ];
    for error in errors {
        for content in contents {
            let problem = FrameProblem { content, error, rejected_in_a_row: 7 };
            let name = incomplete_data_name(Some(problem)).to_str().unwrap();
            let read = incomplete_data_from_name(name).unwrap();
            assert_eq!((read.content, read.error.code()), (content, error.code()), "{name}");
        }
    }
    assert_eq!(incomplete_data_from_name("none"), None);
    for unknown in ["", "Idle", "silent ", "F3 · status", "F1 · oven", "F1 status"] {
        assert_eq!(cook_state_from_name(unknown), None, "{unknown:?}");
        assert_eq!(link_state_from_name(unknown, T), None, "{unknown:?}");
        assert_eq!(incomplete_data_from_name(unknown), None, "{unknown:?}");
    }
}

/// The names in the README's entity table, the one whose header starts with `| Key`.
fn readme_entity_names() -> Vec<String> {
    let path = concat!(env!("CARGO_MANIFEST_DIR"), "/../../esphome/README.md");
    let readme = std::fs::read_to_string(path).unwrap();
    readme
        .lines()
        .skip_while(|line| !line.starts_with("| Key "))
        .skip(2)
        .take_while(|line| line.starts_with('|'))
        .map(|line| line.trim_matches('|').split('|').nth(1).unwrap().trim().to_owned())
        .collect()
}

#[test]
fn entity_names_are_the_readmes() {
    let mut names = readme_entity_names();
    names.sort();
    let mut expected = Entity::ALL.map(|entity| entity.name().to_owned()).to_vec();
    expected.sort();
    assert_eq!(names, expected);
    for entity in Entity::ALL {
        assert_eq!(Entity::from_name(entity.name()), Some(entity), "{entity:?}");
    }
    for unknown in ["", "core temperature", "Core temperature ", "Oven temperature"] {
        assert_eq!(Entity::from_name(unknown), None, "{unknown:?}");
    }
}

#[test]
fn entity_bits_are_distinct() {
    let all = Entity::ALL.iter().fold(0_u16, |bits, entity| {
        assert_eq!(bits & entity.bit(), 0, "{entity:?}");
        bits | entity.bit()
    });
    assert_eq!(all.count_ones() as usize, Entity::ALL.len());
    assert!(Changed::default().is_empty());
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

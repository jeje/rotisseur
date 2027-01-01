//! The C boundary, called as the firmware calls it: every recording replayed through the C
//! functions and through the Rust gateway side by side, and what only the boundary does — driver
//! keys, byte orders, null pointers, NaN and static strings.

#![expect(
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use core::ffi::{CStr, c_char};
use core::ptr;

use rotisseur_c::{
    ROTISSEUR_GATEWAY_SIZE, RotisseurAction, RotisseurActionKind, RotisseurEntities,
    RotisseurFrameStatus, RotisseurGateway, RotisseurStep, RotisseurStepKind, changed_bit,
    rotisseur_gateway_init, rotisseur_gateway_next_step, rotisseur_gateway_on_advertising_data,
    rotisseur_gateway_on_connected, rotisseur_gateway_on_disconnected, rotisseur_gateway_on_frame,
    rotisseur_gateway_on_signal, rotisseur_gateway_poll, rotisseur_gateway_publish,
    rotisseur_gateway_signal_due,
};
use rotisseur_core::AnyDriver;
use rotisseur_core::driver::{Driver, FrameError, GattOperation, Uuid};
use rotisseur_core::gateway::{
    Action, DeviceAddress, Entities, Entity, Gateway, cook_state_name, incomplete_data_name,
    link_state_name,
};
use rotisseur_core::model::Timestamp;
use rotisseur_core::thermomix_sensor::{ThermomixSensor, characteristic};
use rotisseur_testkit::{
    AdvertisementFixture, Event, Scan, at_seconds, recording, recording_fixtures,
};

const PROBE: &CStr = c"thermomix-sensor";

/// Synthetic addresses, locally administered: no device's.
const FIRST: u64 = 0x02_00_00_00_00_01;
const SECOND: u64 = 0x02_00_00_00_00_02;

const DRIVER: AnyDriver = AnyDriver::ThermomixSensor(ThermomixSensor);

fn charger() -> AdvertisementFixture {
    AdvertisementFixture::read("thermomix-sensor", "advertisement-charger.json")
}

fn unrelated() -> AdvertisementFixture {
    AdvertisementFixture::read("thermomix-sensor", "advertisement-unrelated.json")
}

/// A gateway held as the firmware holds it, called through the C functions only.
struct Firmware(Box<RotisseurGateway>);

impl Firmware {
    fn new(driver_key: &CStr, address: Option<u64>) -> Option<Self> {
        let mut storage = Box::<RotisseurGateway>::new_uninit();
        // SAFETY: the storage is valid for writes and the key is nul-terminated.
        let set_up = unsafe {
            rotisseur_gateway_init(
                storage.as_mut_ptr(),
                driver_key.as_ptr(),
                address.is_some(),
                address.unwrap_or(0),
            )
        };
        // SAFETY: `rotisseur_gateway_init` wrote the gateway when it returned true.
        set_up.then(|| Self(unsafe { storage.assume_init() }))
    }

    fn monitoring_any() -> Self {
        Self::new(PROBE, None).unwrap()
    }

    fn advertise(&mut self, address: u64, packet: &[u8]) -> RotisseurAction {
        // SAFETY: the gateway was set up; the packet's bytes are readable.
        unsafe {
            rotisseur_gateway_on_advertising_data(
                &raw mut *self.0,
                address,
                packet.as_ptr(),
                packet.len(),
            )
        }
    }

    fn connected(&mut self, now: Timestamp) {
        // SAFETY: the gateway was set up.
        unsafe { rotisseur_gateway_on_connected(&raw mut *self.0, now.millis()) }
    }

    fn steps(&mut self) -> Vec<RotisseurStep> {
        core::iter::from_fn(|| {
            let mut step = RotisseurStep {
                kind: RotisseurStepKind::Read,
                service: [0; 16],
                characteristic: [0; 16],
            };
            // SAFETY: the gateway was set up; the step is valid for writes.
            unsafe { rotisseur_gateway_next_step(&raw mut *self.0, &raw mut step) }.then_some(step)
        })
        .collect()
    }

    fn frame(&mut self, uuid: Uuid, value: &[u8], now: Timestamp) -> RotisseurFrameStatus {
        let characteristic = esp_idf_bytes(uuid);
        // SAFETY: the gateway was set up; the UUID's 16 bytes and the value are readable.
        unsafe {
            rotisseur_gateway_on_frame(
                &raw mut *self.0,
                &raw const characteristic,
                value.as_ptr(),
                value.len(),
                now.millis(),
            )
        }
    }

    fn disconnected(&mut self, now: Timestamp) {
        // SAFETY: the gateway was set up.
        unsafe { rotisseur_gateway_on_disconnected(&raw mut *self.0, now.millis()) }
    }

    fn poll(&mut self, now: Timestamp) -> RotisseurAction {
        // SAFETY: the gateway was set up.
        unsafe { rotisseur_gateway_poll(&raw mut *self.0, now.millis()) }
    }

    fn signal_due(&mut self, now: Timestamp) -> bool {
        // SAFETY: the gateway was set up.
        unsafe { rotisseur_gateway_signal_due(&raw mut *self.0, now.millis()) }
    }

    fn signal(&mut self, reported_dbm: i32) {
        // SAFETY: the gateway was set up.
        unsafe { rotisseur_gateway_on_signal(&raw mut *self.0, reported_dbm) }
    }

    fn publish(&mut self, now: Timestamp) -> RotisseurEntities {
        let mut entities = RotisseurEntities {
            core_celsius: 0.0,
            ambient_celsius: 0.0,
            target_celsius: 0.0,
            remaining_minutes: 0.0,
            cook_state: ptr::null(),
            link_state: ptr::null(),
            incomplete_data: ptr::null(),
            estimate_seconds: 0.0,
            elapsed_cooking_seconds: 0.0,
            probe_battery_percent: 0.0,
            probe_signal_dbm: 0.0,
            link_signal_dbm: 0.0,
            driver: ptr::null(),
            changed: 0,
        };
        // SAFETY: the gateway was set up; the entities are valid for writes.
        unsafe { rotisseur_gateway_publish(&raw mut *self.0, now.millis(), &raw mut entities) };
        entities
    }
}

/// `uuid` as ESP-IDF stores a 128-bit UUID: the bytes of its text form, last one first.
fn esp_idf_bytes(uuid: Uuid) -> [u8; 16] {
    let mut bytes = *uuid.as_bytes();
    bytes.reverse();
    bytes
}

/// A number the firmware reads: NaN reads unknown.
fn number(value: f32) -> Option<f32> {
    (!value.is_nan()).then_some(value)
}

/// A string the firmware reads: null reads unknown.
fn text(pointer: *const c_char) -> Option<&'static str> {
    // SAFETY: the library hands out null or a pointer to a static nul-terminated string.
    (!pointer.is_null()).then(|| unsafe { CStr::from_ptr(pointer) }.to_str().unwrap())
}

fn action(action: Action) -> RotisseurAction {
    match action {
        Action::None => RotisseurAction { kind: RotisseurActionKind::None, address: 0 },
        Action::Connect(address) => {
            RotisseurAction { kind: RotisseurActionKind::Connect, address: address.bits() }
        }
        Action::Drop => RotisseurAction { kind: RotisseurActionKind::Drop, address: 0 },
    }
}

fn status(result: Result<(), FrameError>) -> RotisseurFrameStatus {
    match result {
        Ok(()) => RotisseurFrameStatus::Ok,
        Err(FrameError::WrongLength { .. }) => RotisseurFrameStatus::WrongLength,
        Err(FrameError::BadChecksum) => RotisseurFrameStatus::BadChecksum,
    }
}

fn step(operation: GattOperation) -> RotisseurStep {
    let (kind, id) = match operation {
        GattOperation::Read(id) => (RotisseurStepKind::Read, id),
        GattOperation::Subscribe(id) => (RotisseurStepKind::Subscribe, id),
        GattOperation::Write(..) => unreachable!("the gateway refuses a driver that writes"),
    };
    RotisseurStep {
        kind,
        service: esp_idf_bytes(id.service),
        characteristic: esp_idf_bytes(id.characteristic),
    }
}

/// Checks that the firmware reads in `published` the values and changes of `expected`.
fn assert_published(published: &RotisseurEntities, expected: (Entities, u16), context: &str) {
    let (values, changed) = expected;
    assert_eq!(number(published.core_celsius), values.core_celsius, "{context}");
    assert_eq!(number(published.ambient_celsius), values.ambient_celsius, "{context}");
    assert_eq!(number(published.target_celsius), values.target_celsius, "{context}");
    #[expect(clippy::cast_precision_loss, reason = "a cook's minutes and seconds stay below 2^24")]
    let float = |value: u32| value as f32;
    let minutes = values.remaining_minutes.map(float);
    assert_eq!(number(published.remaining_minutes), minutes, "{context}");
    let estimate = values.estimate_seconds.map(float);
    assert_eq!(number(published.estimate_seconds), estimate, "{context}");
    let elapsed = values.elapsed_cooking_seconds.map(float);
    assert_eq!(number(published.elapsed_cooking_seconds), elapsed, "{context}");
    let battery = values.battery_percent.map(f32::from);
    assert_eq!(number(published.probe_battery_percent), battery, "{context}");
    let signal = values.signal_dbm.map(f32::from);
    assert_eq!(number(published.probe_signal_dbm), signal, "{context}");
    let link_signal = values.link_signal_dbm.map(f32::from);
    assert_eq!(number(published.link_signal_dbm), link_signal, "{context}");
    assert_eq!(text(published.driver), values.driver, "{context}");
    let cook = values.cook_state.map(|state| cook_state_name(state).to_str().unwrap());
    assert_eq!(text(published.cook_state), cook, "{context}");
    let link = link_state_name(values.link_state).to_str().unwrap();
    assert_eq!(text(published.link_state), Some(link), "{context}");
    let incomplete = incomplete_data_name(values.frame_problem).to_str().unwrap();
    assert_eq!(text(published.incomplete_data), Some(incomplete), "{context}");
    assert_eq!(published.changed, changed, "{context}");
}

#[test]
fn fixture_suite_through_the_c_functions() {
    let packet = charger().advertising_bytes();
    // The other probes' recordings go through their own driver, which the gateway refuses.
    let own = |(probe, _): &(String, String)| probe.as_bytes() == PROBE.to_bytes();
    for (probe, file) in recording_fixtures().into_iter().filter(own) {
        let mut firmware = Firmware::monitoring_any();
        let mut gateway = Gateway::new(DRIVER, None);
        let mut open = false;
        for event in recording(&probe, &file) {
            let at = match &event {
                Event::Frame(frame) => frame.at(),
                Event::Disconnected { t } => at_seconds(*t),
            };
            let context = format!("{file} at {} ms", at.millis());
            match &event {
                Event::Frame(frame) => {
                    if !open {
                        open = true;
                        let expected = charger().with(Scan::Passive, |advertisement| {
                            gateway.on_advertisement(DeviceAddress::new(FIRST), advertisement)
                        });
                        assert_eq!(
                            firmware.advertise(FIRST, &packet),
                            action(expected),
                            "{context}"
                        );
                        gateway.on_connected(at);
                        firmware.connected(at);
                        let expected: Vec<_> =
                            core::iter::from_fn(|| gateway.next_step()).map(step).collect();
                        assert_eq!(firmware.steps(), expected, "{context}");
                    }
                    let uuid = characteristic::named(&frame.characteristic).unwrap();
                    let expected = status(gateway.on_frame(uuid, &frame.value, at));
                    assert_eq!(firmware.frame(uuid, &frame.value, at), expected, "{context}");
                }
                Event::Disconnected { .. } => {
                    open = false;
                    gateway.on_disconnected(at);
                    firmware.disconnected(at);
                }
            }
            assert_eq!(firmware.poll(at), action(gateway.poll(at)), "{context}");
            let (values, changed) = gateway.publish(at);
            assert_published(&firmware.publish(at), (values, changed.bits()), &context);
        }
    }
}

#[test]
fn unknown_driver_key_is_refused() {
    assert!(Firmware::new(c"no-such-probe", None).is_none());
    assert!(Firmware::new(c"", None).is_none());
    assert!(Firmware::new(PROBE, None).is_some());
}

#[test]
fn driver_that_writes_is_refused() {
    assert!(Firmware::new(c"thermopro-tp904", None).is_none());
}

#[test]
fn storage_aligned_on_four_bytes_only_holds_a_gateway() {
    // A heap that aligns on four bytes: storage at an address 4 past a multiple of 8.
    let mut heap = vec![0_u64; ROTISSEUR_GATEWAY_SIZE / 8 + 1];
    let storage = heap.as_mut_ptr().wrapping_byte_add(4).cast::<RotisseurGateway>();
    assert_eq!(storage.addr() % 8, 4);
    // SAFETY: the storage lies inside `heap`, is aligned for `RotisseurGateway` and stays put.
    let set_up = unsafe { rotisseur_gateway_init(storage, PROBE.as_ptr(), false, 0) };
    assert!(set_up);
    let packet = charger().advertising_bytes();
    // SAFETY: the gateway was set up; the packet's bytes are readable.
    let action = unsafe {
        rotisseur_gateway_on_advertising_data(storage, SECOND, packet.as_ptr(), packet.len())
    };
    assert_eq!(action, RotisseurAction { kind: RotisseurActionKind::Connect, address: SECOND });
}

#[test]
fn charger_packet_brings_a_connection_to_its_sender() {
    let packet = charger().advertising_bytes();
    let mut firmware = Firmware::monitoring_any();
    assert_eq!(
        firmware.advertise(SECOND, &packet),
        RotisseurAction { kind: RotisseurActionKind::Connect, address: SECOND }
    );
}

#[test]
fn unrelated_packet_brings_nothing() {
    let mut firmware = Firmware::monitoring_any();
    let nothing = RotisseurAction { kind: RotisseurActionKind::None, address: 0 };
    assert_eq!(firmware.advertise(FIRST, &unrelated().advertising_bytes()), nothing);
    assert_eq!(firmware.advertise(FIRST, &[]), nothing);
    assert_eq!(firmware.advertise(FIRST, &[0xff; 3]), nothing, "malformed");
}

#[test]
fn configured_address_alone_is_monitored() {
    let packet = charger().advertising_bytes();
    let mut firmware = Firmware::new(PROBE, Some(SECOND)).unwrap();
    assert_eq!(firmware.advertise(FIRST, &packet).kind, RotisseurActionKind::None);
    assert_eq!(
        firmware.advertise(SECOND, &packet),
        RotisseurAction { kind: RotisseurActionKind::Connect, address: SECOND }
    );
}

#[test]
fn steps_carry_uuids_as_esp_idf_stores_them() {
    let mut firmware = Firmware::monitoring_any();
    firmware.advertise(FIRST, &charger().advertising_bytes());
    firmware.connected(Timestamp::from_millis(1_000));
    let steps = firmware.steps();
    let script = DRIVER.connection_script();
    assert_eq!(steps.len(), script.len());
    for (step, operation) in steps.iter().zip(script) {
        let id = match operation {
            GattOperation::Read(id) | GattOperation::Subscribe(id) => id,
            GattOperation::Write(..) => unreachable!("the gateway refuses a driver that writes"),
        };
        let text = id.characteristic.hyphenated().to_string();
        let last = u8::from_str_radix(&text[text.len() - 2..], 16).unwrap();
        assert_eq!(step.characteristic[0], last, "{text}: its last byte comes first");
        assert_eq!(Uuid::from_u128(u128::from_le_bytes(step.characteristic)), id.characteristic);
        assert_eq!(Uuid::from_u128(u128::from_le_bytes(step.service)), id.service);
    }
}

#[test]
fn nothing_published_is_known_before_the_first_frame() {
    let mut firmware = Firmware::monitoring_any();
    let published = firmware.publish(Timestamp::from_millis(1_000));
    for value in [
        published.core_celsius,
        published.ambient_celsius,
        published.target_celsius,
        published.remaining_minutes,
        published.estimate_seconds,
        published.elapsed_cooking_seconds,
        published.probe_battery_percent,
        published.probe_signal_dbm,
        published.link_signal_dbm,
    ] {
        assert!(value.is_nan(), "unknown reads NaN, never zero");
    }
    assert!(published.cook_state.is_null());
    assert_eq!(text(published.link_state), Some("waiting"));
    assert_eq!(text(published.incomplete_data), Some("none"));
    assert_eq!(text(published.driver), PROBE.to_str().ok(), "the driver is known from the start");
    assert_eq!(
        published.changed,
        changed_bit(Entity::LinkState)
            | changed_bit(Entity::IncompleteData)
            | changed_bit(Entity::Driver)
    );
    let again = firmware.publish(Timestamp::from_millis(2_000));
    assert_eq!(again.changed, 0, "nothing changed since");
}

#[test]
fn link_signal_crosses_the_boundary() {
    let mut firmware = Firmware::monitoring_any();
    assert!(!firmware.signal_due(Timestamp::from_millis(500)), "no connection, no reading");
    firmware.advertise(FIRST, &charger().advertising_bytes());
    firmware.connected(Timestamp::from_millis(1_000));
    firmware.publish(Timestamp::from_millis(1_000));
    assert!(firmware.signal_due(Timestamp::from_millis(1_000)));
    firmware.signal(-60);
    let published = firmware.publish(Timestamp::from_millis(1_500));
    assert_eq!(number(published.link_signal_dbm), Some(-60.0));
    assert_eq!(published.changed, changed_bit(Entity::LinkSignal));
    assert!(!firmware.signal_due(Timestamp::from_millis(2_000)), "asked at most every 5 s");
    assert!(firmware.signal_due(Timestamp::from_millis(6_000)));
    firmware.signal(127);
    let published = firmware.publish(Timestamp::from_millis(6_500));
    assert!(published.link_signal_dbm.is_nan(), "127 reads no measure");
}

#[test]
fn changed_bits_are_the_gateways() {
    for entity in Entity::ALL {
        assert_eq!(changed_bit(entity), entity.bit(), "{entity:?}");
    }
}

#[test]
fn frame_errors_cross_the_boundary() {
    let status_uuid = characteristic::named("EstimatorCookStatus").unwrap();
    let mut firmware = Firmware::monitoring_any();
    firmware.advertise(FIRST, &charger().advertising_bytes());
    firmware.connected(Timestamp::from_millis(1_000));
    let at = Timestamp::from_millis(2_000);
    assert_eq!(firmware.frame(status_uuid, &[0; 3], at), RotisseurFrameStatus::WrongLength);
    let frame = rotisseur_testkit::frames(
        "thermomix-sensor",
        "2026-12-16-desk.jsonl",
        "EstimatorCookStatus",
    )
    .into_iter()
    .next()
    .unwrap();
    let mut corrupted = frame.value.clone();
    *corrupted.last_mut().unwrap() ^= 0xff;
    assert_eq!(firmware.frame(status_uuid, &corrupted, at), RotisseurFrameStatus::BadChecksum);
    assert_eq!(firmware.frame(status_uuid, &frame.value, at), RotisseurFrameStatus::Ok);
}

#[test]
fn incomplete_data_crosses_the_boundary() {
    let status_uuid = characteristic::named("EstimatorCookStatus").unwrap();
    let mut firmware = Firmware::monitoring_any();
    firmware.advertise(FIRST, &charger().advertising_bytes());
    firmware.connected(Timestamp::from_millis(1_000));
    firmware.publish(Timestamp::from_millis(1_000));
    let frame = rotisseur_testkit::frames(
        "thermomix-sensor",
        "2026-12-16-desk.jsonl",
        "EstimatorCookStatus",
    )
    .into_iter()
    .next()
    .unwrap();
    let cut = frame.value.get(..20).unwrap();
    for millis in [2_000, 3_000, 4_000] {
        let at = Timestamp::from_millis(millis);
        assert_eq!(firmware.frame(status_uuid, cut, at), RotisseurFrameStatus::WrongLength);
    }
    let published = firmware.publish(Timestamp::from_millis(4_000));
    assert_eq!(text(published.incomplete_data), Some("F1 · status"));
    assert_ne!(published.changed & changed_bit(Entity::IncompleteData), 0);
}

#[test]
fn null_pointers_are_ignored() {
    let nothing = RotisseurAction { kind: RotisseurActionKind::None, address: 0 };
    let mut storage = Box::<RotisseurGateway>::new_uninit();
    let characteristic = [0_u8; 16];
    // SAFETY: every pointer is null or valid; the library checks for null before any use.
    unsafe {
        assert!(!rotisseur_gateway_init(ptr::null_mut(), PROBE.as_ptr(), false, 0));
        assert!(!rotisseur_gateway_init(storage.as_mut_ptr(), ptr::null(), false, 0));
        let gateway = ptr::null_mut();
        assert_eq!(rotisseur_gateway_on_advertising_data(gateway, FIRST, ptr::null(), 0), nothing);
        rotisseur_gateway_on_connected(gateway, 0);
        assert!(!rotisseur_gateway_next_step(gateway, ptr::null_mut()));
        assert_eq!(
            rotisseur_gateway_on_frame(gateway, &raw const characteristic, ptr::null(), 0, 0),
            RotisseurFrameStatus::Ok
        );
        rotisseur_gateway_on_disconnected(gateway, 0);
        assert_eq!(rotisseur_gateway_poll(gateway, 0), nothing);
        assert!(!rotisseur_gateway_signal_due(gateway, 0));
        rotisseur_gateway_on_signal(gateway, -60);
        rotisseur_gateway_publish(gateway, 0, ptr::null_mut());
    }
    let mut firmware = Firmware::monitoring_any();
    firmware.advertise(FIRST, &charger().advertising_bytes());
    firmware.connected(Timestamp::from_millis(1_000));
    // SAFETY: the gateway was set up; the other pointers are null, which the library ignores.
    unsafe {
        let gateway = &raw mut *firmware.0;
        assert!(!rotisseur_gateway_next_step(gateway, ptr::null_mut()));
        assert_eq!(
            rotisseur_gateway_on_frame(gateway, ptr::null(), ptr::null(), 0, 0),
            RotisseurFrameStatus::Ok
        );
        rotisseur_gateway_publish(gateway, 0, ptr::null_mut());
    }
    assert_eq!(firmware.steps().len(), DRIVER.connection_script().len(), "no step was lost");
}

//! Rotisseur's gateway rules for firmware in C or C++, through a C ABI: the [`gateway`] module of
//! `rotisseur-core` as `extern "C"` functions over plain structs. The ESPHome component calls them
//! and decides nothing itself.
//!
//! The firmware holds each gateway in a [`RotisseurGateway`], storage whose size and alignment
//! the header gives, statically or as a member of its component: the library holds no memory of
//! its own and never allocates. The storage asks only for the alignment of a `uint32_t`, which
//! every allocator of a 32-bit board gives; the library places the gateway inside it, at the first
//! address aligned for it, so the storage must not move once set up. Every function takes the board's time in milliseconds from a
//! monotonic 64-bit clock.
//!
//! UUIDs cross the boundary as 16 bytes in the order Bluetooth sends them, least significant
//! first, which is how ESP-IDF stores a 128-bit UUID. Device addresses cross as their 48 bits in
//! the low bits of a `uint64_t`, the first byte of the address the most significant.
//!
//! This crate is the only one of the workspace with `unsafe` code: dereferencing the pointers the
//! firmware passes. Each function says what it expects of them under "Safety".
//!
//! [`gateway`]: rotisseur_core::gateway

#![no_std]

// The standard library brings the panic handler on a host, for this crate's tests and for
// clippy; the firmware has none.
#[cfg(not(target_os = "none"))]
extern crate std;

use core::ffi::{CStr, c_char};
use core::mem::{align_of, size_of};
use core::{ptr, slice};

use rotisseur_core::DRIVERS;
use rotisseur_core::driver::{AdvertisingPacket, Driver, FrameError, GattOperation, Uuid};
use rotisseur_core::gateway::{
    Action, DeviceAddress, Entity, Gateway, cook_state_name, incomplete_data_name, link_state_name,
};
use rotisseur_core::model::Timestamp;

/// Storage for one gateway, in 32-bit words; its contents belong to the library.
pub const ROTISSEUR_GATEWAY_WORDS: usize = 224;

/// The size of [`RotisseurGateway`] in bytes, for a `static_assert` on the firmware's side.
pub const ROTISSEUR_GATEWAY_SIZE: usize = 896;

/// The alignment of [`RotisseurGateway`] in bytes, for a `static_assert` on the firmware's side.
pub const ROTISSEUR_GATEWAY_ALIGN: usize = 4;

/// One gateway, as the firmware holds it: storage that only the library reads and writes, set up
/// by [`rotisseur_gateway_init`].
#[repr(C)]
pub struct RotisseurGateway {
    /// The gateway, opaque to the firmware.
    words: [u32; ROTISSEUR_GATEWAY_WORDS],
}

// Every target the library is built for checks that the gateway fits its storage, wherever in
// it `placed` puts the gateway: a heap that aligns only the storage's words leaves up to the
// gateway's alignment less that one word unused before it.
const _: () = {
    assert!(
        size_of::<Gateway>() + align_of::<Gateway>() - align_of::<RotisseurGateway>()
            <= size_of::<RotisseurGateway>()
    );
    assert!(size_of::<RotisseurGateway>() == ROTISSEUR_GATEWAY_SIZE);
    assert!(align_of::<RotisseurGateway>() == ROTISSEUR_GATEWAY_ALIGN);
};

impl core::fmt::Debug for RotisseurGateway {
    fn fmt(&self, formatter: &mut core::fmt::Formatter<'_>) -> core::fmt::Result {
        formatter.debug_struct("RotisseurGateway").finish_non_exhaustive()
    }
}

/// What the firmware does next with its Bluetooth stack.
#[repr(C)]
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RotisseurActionKind {
    /// Nothing.
    None = 0,
    /// Open a connection to `address`, then call [`rotisseur_gateway_on_connected`] or
    /// [`rotisseur_gateway_on_disconnected`].
    Connect = 1,
    /// Close the open connection, then call [`rotisseur_gateway_on_disconnected`].
    Drop = 2,
}

/// An action, with the address to connect to.
#[repr(C)]
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct RotisseurAction {
    /// What to do.
    pub kind: RotisseurActionKind,
    /// The device's address for [`RotisseurActionKind::Connect`], zero
    /// otherwise.
    pub address: u64,
}

impl From<Action> for RotisseurAction {
    fn from(action: Action) -> Self {
        let (kind, address) = match action {
            Action::None => (RotisseurActionKind::None, 0),
            Action::Connect(address) => (RotisseurActionKind::Connect, address.bits()),
            Action::Drop => (RotisseurActionKind::Drop, 0),
        };
        Self { kind, address }
    }
}

/// What a connection step does with its characteristic.
#[repr(C)]
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RotisseurStepKind {
    /// Read it once, then pass the value to [`rotisseur_gateway_on_frame`].
    Read = 0,
    /// Subscribe to its notifications, then pass each to [`rotisseur_gateway_on_frame`].
    Subscribe = 1,
}

/// One connection step: reads and subscriptions only.
#[repr(C)]
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct RotisseurStep {
    /// What to do.
    pub kind: RotisseurStepKind,
    /// The service that holds the characteristic, least significant byte first.
    pub service: [u8; 16],
    /// The characteristic, least significant byte first.
    pub characteristic: [u8; 16],
}

/// How a frame was taken.
#[repr(C)]
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RotisseurFrameStatus {
    /// Decoded, or ignored outside an open connection.
    Ok = 0,
    /// Dropped: not the length its characteristic defines.
    WrongLength = 1,
    /// Dropped: its checksum does not match.
    BadChecksum = 2,
}

/// Core temperature changed: a bit of [`RotisseurEntities::changed`].
pub const ROTISSEUR_CHANGED_CORE_TEMPERATURE: u16 = 1;
/// Ambient temperature changed.
pub const ROTISSEUR_CHANGED_AMBIENT_TEMPERATURE: u16 = 2;
/// Target temperature changed.
pub const ROTISSEUR_CHANGED_TARGET_TEMPERATURE: u16 = 4;
/// Remaining time changed.
pub const ROTISSEUR_CHANGED_REMAINING_TIME: u16 = 8;
/// Cook state changed.
pub const ROTISSEUR_CHANGED_COOK_STATE: u16 = 16;
/// Link state changed.
pub const ROTISSEUR_CHANGED_LINK_STATE: u16 = 32;
/// Incomplete data changed: a frame problem appeared, changed code or content, or cleared.
pub const ROTISSEUR_CHANGED_INCOMPLETE_DATA: u16 = 64;
/// The probe's estimate changed.
pub const ROTISSEUR_CHANGED_ESTIMATE: u16 = 128;
/// Elapsed cooking time changed.
pub const ROTISSEUR_CHANGED_ELAPSED_COOKING_TIME: u16 = 256;
/// The probe's battery level changed.
pub const ROTISSEUR_CHANGED_PROBE_BATTERY: u16 = 512;
/// The probe's signal strength changed.
pub const ROTISSEUR_CHANGED_PROBE_SIGNAL: u16 = 1024;
/// The driver is published: on the first publication only.
pub const ROTISSEUR_CHANGED_DRIVER: u16 = 2048;
/// The link's signal strength changed.
pub const ROTISSEUR_CHANGED_LINK_SIGNAL: u16 = 4096;

/// The values to publish, with those that changed since the last publication. A number is NaN
/// when unknown, which ESPHome publishes as unknown.
#[repr(C)]
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct RotisseurEntities {
    /// Core temperature, in degrees Celsius.
    pub core_celsius: f32,
    /// Ambient temperature measured by the probe, in degrees Celsius.
    pub ambient_celsius: f32,
    /// Target core temperature, in degrees Celsius.
    pub target_celsius: f32,
    /// Remaining time in whole minutes, rounded up.
    pub remaining_minutes: f32,
    /// Cook state, a static string; null while unknown.
    pub cook_state: *const c_char,
    /// Link state, a static string.
    pub link_state: *const c_char,
    /// Incomplete data, a static string: the frame problem's code and content, as `F1 · status`,
    /// or `none`.
    pub incomplete_data: *const c_char,
    /// The probe's estimate of the remaining time, in seconds, as the driver decoded it.
    pub estimate_seconds: f32,
    /// Time since the cook entered the cooking state, in seconds.
    pub elapsed_cooking_seconds: f32,
    /// The probe's battery level, in percent.
    pub probe_battery_percent: f32,
    /// The probe's signal strength as the device the gateway connects to hears it, in dBm.
    pub probe_signal_dbm: f32,
    /// The signal strength at which the board hears the device it connects to, in dBm.
    pub link_signal_dbm: f32,
    /// The key of the driver that follows the probe, a static string such as
    /// `thermomix-sensor`.
    pub driver: *const c_char,
    /// The entities to publish, one `ROTISSEUR_CHANGED_*` bit each.
    pub changed: u16,
}

/// Sets up `gateway` to monitor a device of the driver whose key is `driver_key`, such as
/// `"thermomix-sensor"`: the one at `address` only when `has_address`, or else the first one whose
/// advertising packet the driver claims. Returns false, and leaves `gateway` as it was, when no
/// driver has this key, or when its driver writes to its probe: the firmware writes nothing yet.
///
/// # Safety
///
/// `gateway` points to storage the firmware owns, valid for writes, that stays at this address for
/// as long as the gateway is used; `driver_key` points to a nul-terminated string. Neither is null.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn rotisseur_gateway_init(
    gateway: *mut RotisseurGateway,
    driver_key: *const c_char,
    has_address: bool,
    address: u64,
) -> bool {
    if gateway.is_null() || driver_key.is_null() {
        return false;
    }
    // SAFETY: the caller passes a nul-terminated string, checked non-null above.
    let key = unsafe { CStr::from_ptr(driver_key) };
    let Some(driver) = DRIVERS.iter().find(|driver| key.to_bytes() == driver.key().as_bytes())
    else {
        return false;
    };
    // The firmware carries out no write yet: a driver whose connection writes, such as the
    // ThermoPro TP904's login, waits for the gateway's TP90x platform (stage 5).
    let writes = |operation: &GattOperation| matches!(operation, GattOperation::Write(..));
    if driver.connection_script().iter().any(writes) {
        return false;
    }
    let configured = has_address.then(|| DeviceAddress::new(address));
    // SAFETY: the caller passes storage valid for writes, checked non-null above; `placed` gives an
    // address aligned for a `Gateway`, and the constant assertions above check that one fits the
    // storage from there. Writing without reading drops nothing, since the storage holds no
    // gateway yet or one that owns no resource.
    unsafe { ptr::write(placed(gateway), Gateway::new(*driver, configured)) };
    true
}

/// Takes an advertising packet received from `address`: `data` is the packet's `length` bytes as
/// the controller received them, without the scan response. Returns what to do next.
///
/// # Safety
///
/// `gateway` was set up by [`rotisseur_gateway_init`]; `data` points to `length` readable bytes,
/// or is null with a `length` of zero.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn rotisseur_gateway_on_advertising_data(
    gateway: *mut RotisseurGateway,
    address: u64,
    data: *const u8,
    length: usize,
) -> RotisseurAction {
    // SAFETY: as the caller guarantees.
    let (Some(gateway), bytes) = (unsafe { gateway_mut(gateway) }, unsafe { bytes(data, length) })
    else {
        return Action::None.into();
    };
    let packet = AdvertisingPacket::parse(bytes);
    gateway.on_advertisement(DeviceAddress::new(address), &packet.advertisement()).into()
}

/// Records that the connection asked for opened at `now_ms`.
///
/// # Safety
///
/// `gateway` was set up by [`rotisseur_gateway_init`].
#[unsafe(no_mangle)]
pub unsafe extern "C" fn rotisseur_gateway_on_connected(
    gateway: *mut RotisseurGateway,
    now_ms: u64,
) {
    // SAFETY: as the caller guarantees.
    if let Some(gateway) = unsafe { gateway_mut(gateway) } {
        gateway.on_connected(Timestamp::from_millis(now_ms));
    }
}

/// Writes the next connection step to run into `step`, and returns true; returns false once every
/// step has run, or outside an open connection.
///
/// # Safety
///
/// `gateway` was set up by [`rotisseur_gateway_init`]; `step` is valid for writes.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn rotisseur_gateway_next_step(
    gateway: *mut RotisseurGateway,
    step: *mut RotisseurStep,
) -> bool {
    // SAFETY: as the caller guarantees.
    let Some(gateway) = (unsafe { gateway_mut(gateway) }) else {
        return false;
    };
    if step.is_null() {
        return false;
    }
    let Some(operation) = gateway.next_step() else {
        return false;
    };
    let (kind, id) = match operation {
        GattOperation::Read(id) => (RotisseurStepKind::Read, id),
        GattOperation::Subscribe(id) => (RotisseurStepKind::Subscribe, id),
        // Unreachable: `rotisseur_gateway_init` refuses a driver that writes.
        GattOperation::Write(..) => return false,
    };
    let next = RotisseurStep {
        kind,
        service: uuid_bytes(id.service),
        characteristic: uuid_bytes(id.characteristic),
    };
    // SAFETY: the caller passes a pointer valid for writes, checked non-null above.
    unsafe { ptr::write(step, next) };
    true
}

/// Takes a frame read or notified from `characteristic`, 16 bytes least significant first, at
/// `now_ms`: `length` bytes at `data`.
///
/// # Safety
///
/// `gateway` was set up by [`rotisseur_gateway_init`]; `characteristic` points to 16 readable
/// bytes; `data` points to `length` readable bytes, or is null with a `length` of zero.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn rotisseur_gateway_on_frame(
    gateway: *mut RotisseurGateway,
    characteristic: *const [u8; 16],
    data: *const u8,
    length: usize,
    now_ms: u64,
) -> RotisseurFrameStatus {
    // SAFETY: as the caller guarantees.
    let (Some(gateway), value) = (unsafe { gateway_mut(gateway) }, unsafe { bytes(data, length) })
    else {
        return RotisseurFrameStatus::Ok;
    };
    if characteristic.is_null() {
        return RotisseurFrameStatus::Ok;
    }
    // SAFETY: the caller passes 16 readable bytes, checked non-null above.
    let characteristic = Uuid::from_u128(u128::from_le_bytes(unsafe { *characteristic }));
    match gateway.on_frame(characteristic, value, Timestamp::from_millis(now_ms)) {
        Ok(()) => RotisseurFrameStatus::Ok,
        Err(FrameError::WrongLength { .. }) => RotisseurFrameStatus::WrongLength,
        Err(FrameError::BadChecksum) => RotisseurFrameStatus::BadChecksum,
    }
}

/// Records that the connection ended at `now_ms`, whoever closed it, or that an attempt ended
/// without opening.
///
/// # Safety
///
/// `gateway` was set up by [`rotisseur_gateway_init`].
#[unsafe(no_mangle)]
pub unsafe extern "C" fn rotisseur_gateway_on_disconnected(
    gateway: *mut RotisseurGateway,
    now_ms: u64,
) {
    // SAFETY: as the caller guarantees.
    if let Some(gateway) = unsafe { gateway_mut(gateway) } {
        gateway.on_disconnected(Timestamp::from_millis(now_ms));
    }
}

/// What to do at `now_ms`, asked regularly, for instance from the component's loop.
///
/// # Safety
///
/// `gateway` was set up by [`rotisseur_gateway_init`].
#[unsafe(no_mangle)]
pub unsafe extern "C" fn rotisseur_gateway_poll(
    gateway: *mut RotisseurGateway,
    now_ms: u64,
) -> RotisseurAction {
    // SAFETY: as the caller guarantees.
    match unsafe { gateway_mut(gateway) } {
        Some(gateway) => gateway.poll(Timestamp::from_millis(now_ms)).into(),
        None => Action::None.into(),
    }
}

/// Whether to read the signal strength of the open connection at `now_ms`: true every 5 s while it
/// lasts, asked regularly like [`rotisseur_gateway_poll`]. When true, the firmware asks its
/// Bluetooth stack for the connection's RSSI and passes the result to
/// [`rotisseur_gateway_on_signal`].
///
/// # Safety
///
/// `gateway` was set up by [`rotisseur_gateway_init`].
#[unsafe(no_mangle)]
pub unsafe extern "C" fn rotisseur_gateway_signal_due(
    gateway: *mut RotisseurGateway,
    now_ms: u64,
) -> bool {
    // SAFETY: as the caller guarantees.
    unsafe { gateway_mut(gateway) }
        .is_some_and(|gateway| gateway.signal_due(Timestamp::from_millis(now_ms)))
}

/// Takes the RSSI the Bluetooth stack read for the open connection, in dBm: 127, or a value out
/// of range, reads as no measure.
///
/// # Safety
///
/// `gateway` was set up by [`rotisseur_gateway_init`].
#[unsafe(no_mangle)]
pub unsafe extern "C" fn rotisseur_gateway_on_signal(
    gateway: *mut RotisseurGateway,
    reported_dbm: i32,
) {
    // SAFETY: as the caller guarantees.
    if let Some(gateway) = unsafe { gateway_mut(gateway) } {
        gateway.on_signal(reported_dbm);
    }
}

/// Writes into `entities` the values at `now_ms`, with the entities that changed since the last
/// call; on the first call, every entity with a value, the link state, incomplete data and the
/// driver.
///
/// # Safety
///
/// `gateway` was set up by [`rotisseur_gateway_init`]; `entities` is valid for writes.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn rotisseur_gateway_publish(
    gateway: *mut RotisseurGateway,
    now_ms: u64,
    entities: *mut RotisseurEntities,
) {
    // SAFETY: as the caller guarantees.
    let Some(gateway) = (unsafe { gateway_mut(gateway) }) else {
        return;
    };
    if entities.is_null() {
        return;
    }
    let driver = gateway.driver();
    let (values, changed) = gateway.publish(Timestamp::from_millis(now_ms));
    let published = RotisseurEntities {
        core_celsius: values.core_celsius.unwrap_or(f32::NAN),
        ambient_celsius: values.ambient_celsius.unwrap_or(f32::NAN),
        target_celsius: values.target_celsius.unwrap_or(f32::NAN),
        remaining_minutes: values.remaining_minutes.map_or(f32::NAN, minutes),
        cook_state: values.cook_state.map_or(ptr::null(), |state| cook_state_name(state).as_ptr()),
        link_state: link_state_name(values.link_state).as_ptr(),
        incomplete_data: incomplete_data_name(values.frame_problem).as_ptr(),
        estimate_seconds: values.estimate_seconds.map_or(f32::NAN, seconds),
        elapsed_cooking_seconds: values.elapsed_cooking_seconds.map_or(f32::NAN, seconds),
        probe_battery_percent: values.battery_percent.map_or(f32::NAN, f32::from),
        probe_signal_dbm: values.signal_dbm.map_or(f32::NAN, f32::from),
        link_signal_dbm: values.link_signal_dbm.map_or(f32::NAN, f32::from),
        driver: values.driver.map_or(ptr::null(), |_| driver.key_name().as_ptr()),
        changed: changed.bits(),
    };
    // SAFETY: the caller passes a pointer valid for writes, checked non-null above.
    unsafe { ptr::write(entities, published) };
}

/// The `ROTISSEUR_CHANGED_*` bit of `entity`, which the header spells as a literal.
#[must_use]
pub const fn changed_bit(entity: Entity) -> u16 {
    match entity {
        Entity::CoreTemperature => ROTISSEUR_CHANGED_CORE_TEMPERATURE,
        Entity::AmbientTemperature => ROTISSEUR_CHANGED_AMBIENT_TEMPERATURE,
        Entity::TargetTemperature => ROTISSEUR_CHANGED_TARGET_TEMPERATURE,
        Entity::RemainingTime => ROTISSEUR_CHANGED_REMAINING_TIME,
        Entity::CookState => ROTISSEUR_CHANGED_COOK_STATE,
        Entity::LinkState => ROTISSEUR_CHANGED_LINK_STATE,
        Entity::IncompleteData => ROTISSEUR_CHANGED_INCOMPLETE_DATA,
        Entity::Estimate => ROTISSEUR_CHANGED_ESTIMATE,
        Entity::ElapsedCookingTime => ROTISSEUR_CHANGED_ELAPSED_COOKING_TIME,
        Entity::Battery => ROTISSEUR_CHANGED_PROBE_BATTERY,
        Entity::ProbeSignal => ROTISSEUR_CHANGED_PROBE_SIGNAL,
        Entity::Driver => ROTISSEUR_CHANGED_DRIVER,
        Entity::LinkSignal => ROTISSEUR_CHANGED_LINK_SIGNAL,
    }
}

/// Where the gateway lives in `storage`: its first address aligned for a `Gateway`, which a heap
/// that aligns only the storage's words may put past its start. Null stays null.
#[expect(
    clippy::cast_ptr_alignment,
    reason = "the offset moves the pointer to an address aligned for a `Gateway`"
)]
fn placed(storage: *mut RotisseurGateway) -> *mut Gateway {
    let misalignment = storage.addr() % align_of::<Gateway>();
    let offset = (align_of::<Gateway>() - misalignment) % align_of::<Gateway>();
    storage.cast::<u8>().wrapping_add(offset).cast::<Gateway>()
}

/// The gateway in `storage`, or `None` when the pointer is null.
///
/// # Safety
///
/// `storage` is null, or was set up by [`rotisseur_gateway_init`], has not moved since, and is not
/// otherwise borrowed.
unsafe fn gateway_mut<'a>(storage: *mut RotisseurGateway) -> Option<&'a mut Gateway> {
    // SAFETY: a storage set up by `rotisseur_gateway_init` holds a `Gateway` where `placed` says,
    // aligned, since it has not moved; the caller does not borrow it elsewhere during the call.
    unsafe { placed(storage).as_mut() }
}

/// The `length` bytes at `data`; none when `data` is null.
///
/// # Safety
///
/// `data` is null, or points to `length` readable bytes that do not change during the call.
unsafe fn bytes<'a>(data: *const u8, length: usize) -> &'a [u8] {
    if data.is_null() {
        return &[];
    }
    // SAFETY: as the caller guarantees.
    unsafe { slice::from_raw_parts(data, length) }
}

/// `uuid` as 16 bytes, least significant first.
const fn uuid_bytes(uuid: Uuid) -> [u8; 16] {
    uuid.as_u128().to_le_bytes()
}

/// `minutes` as a number ESPHome publishes.
#[expect(
    clippy::cast_precision_loss,
    reason = "a cook's minutes stay far below 2^24, which an f32 holds exactly"
)]
fn minutes(minutes: u32) -> f32 {
    minutes as f32
}

/// `seconds` as a number ESPHome publishes.
#[expect(
    clippy::cast_precision_loss,
    reason = "a cook's seconds stay far below 2^24, about 194 days, which an f32 holds exactly"
)]
fn seconds(seconds: u32) -> f32 {
    seconds as f32
}

/// The firmware's panic handler: a panic stops the board through ESP-IDF's `abort`, which logs it
/// and restarts. The library is written not to panic; this is the last resort.
#[cfg(target_os = "none")]
#[panic_handler]
fn panic(_: &core::panic::PanicInfo<'_>) -> ! {
    unsafe extern "C" {
        /// The C library's `abort`.
        safe fn abort() -> !;
    }
    abort()
}

//! Whether a signal strength a Bluetooth controller reports was measured at all.
//!
//! The Bluetooth Core specification gives a received signal strength as a signed byte in dBm, from
//! -127 to 126, and reserves 127 for "not available". Controllers and their stacks pass that 127
//! on as they read it: Android's scan results, the ESP32's two Bluetooth stacks, and ESPHome
//! after them. Every client turns what it reads into a measure here, at its boundary, so that a
//! missing measure never shows as the strongest signal.

/// The weakest signal a controller can report, in dBm.
pub const WEAKEST_DBM: i32 = -127;

/// The strongest signal a controller can report, in dBm; the next value, 127, means none.
pub const STRONGEST_DBM: i32 = 126;

/// The signal strength in `reported_dbm`, or none when the controller did not measure it: 127,
/// the Bluetooth Core's "not available", or any value outside its range.
#[must_use]
pub fn measured_rssi(reported_dbm: i32) -> Option<i8> {
    if (WEAKEST_DBM..=STRONGEST_DBM).contains(&reported_dbm) {
        i8::try_from(reported_dbm).ok()
    } else {
        None
    }
}

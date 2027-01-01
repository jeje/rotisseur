//! The probe listing: how a client names and describes the probes it lists, as the core does.

use rotisseur_core::listing;

/// How strongly a scan received a probe's advertisement, for people.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum ScanSignalLevel {
    /// A strong signal.
    Good,
    /// A middling signal.
    Fair,
    /// A weak signal.
    Weak,
}

/// Whether a saved probe is nearby, inferred without connecting to it.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum Presence {
    /// Heard within the core's nearby window.
    Nearby,
    /// Not heard within the core's nearby window.
    Away {
        /// When it was last heard, in milliseconds since the Unix epoch.
        last_seen_unix_millis: u64,
    },
    /// Never heard since it was saved.
    Unseen,
}

impl From<listing::ScanSignalLevel> for ScanSignalLevel {
    fn from(value: listing::ScanSignalLevel) -> Self {
        match value {
            listing::ScanSignalLevel::Good => Self::Good,
            listing::ScanSignalLevel::Fair => Self::Fair,
            listing::ScanSignalLevel::Weak => Self::Weak,
        }
    }
}

impl From<listing::Presence> for Presence {
    fn from(value: listing::Presence) -> Self {
        match value {
            listing::Presence::Nearby => Self::Nearby,
            listing::Presence::Away { last_seen_unix_millis } => {
                Self::Away { last_seen_unix_millis }
            }
            listing::Presence::Unseen => Self::Unseen,
        }
    }
}

/// The address key of `address`: the form in which a client compares Bluetooth addresses, the
/// address in upper case.
#[uniffi::export]
#[must_use]
pub fn address_key(address: &str) -> String {
    listing::address_key(address).to_string()
}

/// The probe labels of the probes whose driver keys are `driver_keys`, in their order: saved
/// probes first, in the order of pairing, then nearby probes not saved yet.
#[uniffi::export]
#[must_use]
pub fn probe_labels(driver_keys: &[String]) -> Vec<String> {
    listing::probe_labels(driver_keys).map(|label| label.to_string()).collect()
}

/// The short label of `label`, the probe label of a probe whose driver key is `driver_key`: the
/// driver's short name in place of its name, the number kept, for where little room is left, as at
/// the top of a watch's screen. Any other label stays as it is.
#[uniffi::export]
#[must_use]
pub fn short_label(driver_key: &str, label: &str) -> String {
    listing::short_label(driver_key, label).to_string()
}

/// The signal strength in `reported_dbm`, as a Bluetooth controller reports it, or null when the
/// controller did not measure it: 127, its "not available", or any value outside -127 to 126.
#[uniffi::export]
#[must_use]
pub fn measured_rssi(reported_dbm: i32) -> Option<i8> {
    rotisseur_core::signal::measured_rssi(reported_dbm)
}

/// The scan signal level of an advertisement received at `signal_dbm`, a measured signal: see
/// [`measured_rssi`].
#[uniffi::export]
#[must_use]
pub fn scan_signal_level(signal_dbm: i32) -> ScanSignalLevel {
    listing::scan_signal_level(signal_dbm).into()
}

/// The presence at `now_unix_millis` of a saved probe last heard at `last_seen_unix_millis`, or
/// never when it is null. Both times come from the client's wall clock, in milliseconds since the
/// Unix epoch.
#[uniffi::export]
#[must_use]
pub fn presence(last_seen_unix_millis: Option<u64>, now_unix_millis: u64) -> Presence {
    listing::presence(last_seen_unix_millis, now_unix_millis).into()
}

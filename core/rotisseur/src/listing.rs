//! How every client lists probes, so that the Android app, the gateway and the Mac app name and
//! describe a probe alike: when two Bluetooth addresses are one probe ([`address_key`]), how
//! probes are named and those of one type told apart ([`probe_labels`]), how a label shortens where
//! little room is left ([`short_label`]), how strongly a scan heard a probe
//! ([`scan_signal_level`]), and whether a saved probe is nearby ([`presence`]).
//!
//! [`presence`] is the one rule of the core on the wall clock rather than a monotonic one: a
//! probe's last-seen time is saved with it and outlives the client's process. It still reads no
//! clock of its own; the client gives both times.

use core::fmt::{self, Display, Formatter, Write};

use rotisseur_domain::driver::Driver;

use crate::DRIVERS;

/// An address as clients compare it: two addresses that differ only in case are one probe, so that
/// an address saved in one spelling still finds its probe, and the system's association with it,
/// in another. Shown, it is the address in upper case. Made by [`address_key`].
#[derive(Debug, Clone, Copy)]
pub struct AddressKey<'a>(&'a str);

/// The address key of `address`.
#[must_use]
pub const fn address_key(address: &str) -> AddressKey<'_> {
    AddressKey(address)
}

impl PartialEq for AddressKey<'_> {
    fn eq(&self, other: &Self) -> bool {
        self.0.eq_ignore_ascii_case(other.0)
    }
}

impl Eq for AddressKey<'_> {}

impl Display for AddressKey<'_> {
    fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
        self.0.chars().try_for_each(|c| f.write_char(c.to_ascii_uppercase()))
    }
}

/// How a client names a probe: its type's name, then its number from the second probe of that
/// type on. Shown, it is "Name" for the first probe of a type, "Name (2)" for the second, and so
/// on. Clients number saved probes first, in the order of pairing, then nearby probes not saved
/// yet, so that a nearby probe never goes by a saved probe's label. Once saved, a probe takes its
/// number among the saved probes.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct ProbeLabel<'a> {
    /// The probe type's name for people.
    pub name: &'a str,
    /// The probe's number among the probes of its type, from 1.
    pub number: usize,
}

impl Display for ProbeLabel<'_> {
    fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
        f.write_str(self.name)?;
        if self.number > 1 {
            write!(f, " ({})", self.number)?;
        }
        Ok(())
    }
}

/// The probe labels of the probes whose driver keys are `keys`, in their order
/// (`probe-listing` › Probe labels). A label takes its name from the registered driver with the
/// key, or the key itself when none has it, as for a saved probe whose driver was removed. The
/// client passes its saved probes first, in the order of pairing, then the nearby probes not saved
/// yet, so that a nearby probe never goes by a saved probe's label.
pub fn probe_labels<K: AsRef<str> + PartialEq>(keys: &[K]) -> impl Iterator<Item = ProbeLabel<'_>> {
    keys.iter().zip(numbers(keys)).map(|(key, number)| {
        let key = key.as_ref();
        let name =
            DRIVERS.iter().find(|driver| driver.key() == key).map_or(key, |driver| driver.name());
        ProbeLabel { name, number }
    })
}

/// A probe label with its driver's short name in place of its name, for where little room is left,
/// as at the top of a watch's screen: "Thermomix (2)" for "Thermomix Sensor (2)". Made by
/// [`short_label`].
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct ShortLabel<'a> {
    /// The driver's short name, or the label's own start when it has none.
    pub name: &'a str,
    /// The rest of the label: its number, if any.
    pub rest: &'a str,
}

impl Display for ShortLabel<'_> {
    fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
        f.write_str(self.name)?;
        f.write_str(self.rest)
    }
}

/// The short label of `label`, the probe label of a probe whose driver key is `key`
/// (`probe-listing` › Short labels): the registered driver's short name in place of its name, the
/// number kept. A label that does not start with that driver's name, as one saved before the
/// driver was renamed, or of a key that no registered driver has, stays as it is.
#[must_use]
pub fn short_label<'a>(key: &str, label: &'a str) -> ShortLabel<'a> {
    DRIVERS
        .iter()
        .find(|driver| driver.key() == key)
        .and_then(|driver| {
            let rest = label.strip_prefix(driver.name())?;
            (rest.is_empty() || rest.starts_with(" ("))
                .then(|| ShortLabel { name: driver.short_name(), rest })
        })
        .unwrap_or(ShortLabel { name: label, rest: "" })
}

/// The number of each of `items` among the items equal to it, in their order, from 1: the second
/// item equal to an earlier one is 2, the third 3, and so on.
fn numbers<T: PartialEq>(items: &[T]) -> impl Iterator<Item = usize> + '_ {
    items.iter().enumerate().map(|(index, item)| {
        items.iter().take(index).filter(|earlier| *earlier == item).count() + 1
    })
}

/// How strongly a scan received a probe's advertisement, for people: shown while a person picks a
/// probe to pair. The cook screen's signal comes from the driver instead.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum ScanSignalLevel {
    /// From [`GOOD_FROM_DBM`] up.
    Good,
    /// From [`FAIR_FROM_DBM`] up to below [`GOOD_FROM_DBM`].
    Fair,
    /// Below [`FAIR_FROM_DBM`].
    Weak,
}

/// The weakest signal, in dBm, that is still [`ScanSignalLevel::Good`]. Measured on a phone, in
/// `docs/research/2026-12-21-scan-signal.md`: a charger 0.5 m and 3 m away reads good, behind a
/// wall fair.
pub const GOOD_FROM_DBM: i32 = -70;

/// The weakest signal, in dBm, that is still [`ScanSignalLevel::Fair`]. Measured on a phone, in
/// `docs/research/2026-12-21-scan-signal.md`: behind a wall, the weakest reading was -84 dBm, so
/// weak stays unmeasured.
pub const FAIR_FROM_DBM: i32 = -85;

/// The scan signal level of an advertisement received at `signal_dbm`, a measured signal: a client
/// passes what its controller reports through [`measured_rssi`](crate::signal::measured_rssi)
/// first, and shows no level when it gives none.
#[must_use]
pub const fn scan_signal_level(signal_dbm: i32) -> ScanSignalLevel {
    if signal_dbm >= GOOD_FROM_DBM {
        ScanSignalLevel::Good
    } else if signal_dbm >= FAIR_FROM_DBM {
        ScanSignalLevel::Fair
    } else {
        ScanSignalLevel::Weak
    }
}

/// Whether a saved probe is nearby, inferred without connecting to it.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum Presence {
    /// Heard less than [`NEARBY_WITHIN_MILLIS`] ago.
    Nearby,
    /// Not heard for [`NEARBY_WITHIN_MILLIS`] or longer.
    Away {
        /// When it was last heard, in milliseconds since the Unix epoch.
        last_seen_unix_millis: u64,
    },
    /// Never heard since it was saved.
    Unseen,
}

/// How long a saved probe stays [`Presence::Nearby`] after a client last heard it, in
/// milliseconds. Measured on a phone, in `docs/research/2026-12-21-scan-signal.md`: a scan at full
/// rate heard a charger behind a wall at least every 13.1 s, but a scan the system had slowed down
/// went up to 75.6 s. A client keeps its scan at full rate.
pub const NEARBY_WITHIN_MILLIS: u64 = 30_000;

/// The presence of a saved probe last heard at `last_seen_unix_millis`, or never when it is
/// `None`, at `now_unix_millis`. Both are milliseconds since the Unix epoch, on the client's wall
/// clock. A last-seen time later than now, after the clock was set back, counts as away: a probe is
/// never shown nearby on a time the client cannot trust.
#[must_use]
pub const fn presence(last_seen_unix_millis: Option<u64>, now_unix_millis: u64) -> Presence {
    let Some(last_seen_unix_millis) = last_seen_unix_millis else {
        return Presence::Unseen;
    };
    match now_unix_millis.checked_sub(last_seen_unix_millis) {
        Some(elapsed) if elapsed < NEARBY_WITHIN_MILLIS => Presence::Nearby,
        _ => Presence::Away { last_seen_unix_millis },
    }
}

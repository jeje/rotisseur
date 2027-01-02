//! Rotisseur's core for clients in other languages, such as the Android app, through UniFFI.
//!
//! The core is `no_std` and borrows static data; this crate copies what a client needs into owned
//! values that UniFFI carries, and reaches the drivers through `rotisseur-core` only. Each type
//! mirrors a core type field for field, and its conversion names every field and variant of the
//! core type, so that one added to the core fails to compile here until it is mirrored.

mod discovery;
mod drivers;
mod event_stream;
mod frame_log;
mod listing;
mod monitor;
mod session;
mod snapshot;

pub use discovery::{
    Advertisement, DiscoveryCondition, DiscoveryFilter, DiscoveryRule, ManufacturerData, claimant,
};
pub use drivers::{Capability, CharacteristicId, DriverInfo, GattOperation, drivers};
pub use event_stream::{
    GatewayListing, GatewayProbe, UnfollowedDevice, UnfollowedReason, event_stream_probe,
};
pub use frame_log::FrameLog;
pub use listing::{
    Presence, ScanSignalLevel, address_key, measured_rssi, presence, probe_labels,
    scan_signal_level, short_label,
};
pub use monitor::{
    CookEvent, CookSummary, FrameContent, FrameProblem, FrameProblemKind, LinkState, ProbeMonitor,
    RemainingTime,
};
use rotisseur_core::driver::Uuid;
pub use session::{BindingError, Disconnection, FrameError, ProbeSession};
pub use snapshot::{Channel, ChannelKind, CookState, CookStatus, Snapshot};

uniffi::setup_scaffolding!();

// A UUID crosses as its lowercase hyphenated text, which the Kotlin bindings turn into the
// `java.util.UUID` that Android's Bluetooth API takes.
uniffi::custom_type!(Uuid, String, {
    remote,
    lower: |uuid| uuid.to_string(),
    try_lift: |text| Ok(Uuid::try_parse(&text)?),
});

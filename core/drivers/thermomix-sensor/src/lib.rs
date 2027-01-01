//! Thermomix® Sensor driver: reads the probe through its charger, read-only, while a Thermomix
//! keeps driving the cook.
//!
//! Every format comes from `docs/PROTOCOL.md`; section numbers below refer to it.

#![no_std]

use crc::{CRC_16_XMODEM, Crc, NoTable};
use rotisseur_domain::driver::{
    CharacteristicId, Disconnection, DiscoveryCondition, DiscoveryFilter, DiscoveryRule, Driver,
    FrameContent, FrameError, GattOperation, Session, Uuid, uuid,
};
use rotisseur_domain::model::{
    Capabilities, Capability, Channel, ChannelKind, CookState, CookStatus, Snapshot, Timestamp,
};

/// The service the charger advertises and holds every characteristic in (§ 2, § 3).
pub const SERVICE: Uuid = uuid!("89145240-0c04-4713-96a4-0c88f15d6120");

/// The charger advertises its service in the advertising packet; its name travels only in the scan
/// response, which passive scanners never receive, so the name is not a criterion (§ 2).
const DISCOVERY_FILTER: DiscoveryFilter = DiscoveryFilter {
    rules: &[DiscoveryRule { conditions: &[DiscoveryCondition::Service(SERVICE)] }],
};

/// Characteristics of the charger's service, by the names its own descriptors give them (§ 3).
pub mod characteristic {
    use rotisseur_domain::driver::{Uuid, uuid};

    /// Core and ambient temperatures, every ≈ 2 s (§ 4.1).
    pub const PROBE_TEMP: Uuid = uuid!("7edda774-045e-4bbf-909b-45d1991a2876");
    /// Probe battery, scale not established (§ 4.4).
    pub const PROBE_BATTERY: Uuid = uuid!("2adb4877-68d8-4884-bd3c-d83853bf27b8");
    /// Charger battery and probe presence (§ 4.4, § 4.5). Its descriptor calls it `M+Battery`.
    pub const CHARGER_BATTERY: Uuid = uuid!("22db81c4-d125-4e8f-99a4-3609e4c9a017");
    /// Command channel. Never written.
    pub const STATUS_CMD: Uuid = uuid!("e03c6ccc-2aa7-40a4-8a66-c98b599b737a");
    /// Probe to charger signal strength (§ 4.3).
    pub const PROBE_RSSI: Uuid = uuid!("370aabe7-4837-4bee-aadc-cd1836dbce53");
    /// Not understood, and not used: an open question of § 6, for the next recordings (§ 4.9).
    pub const CHARGER_TEMP: Uuid = uuid!("bb9b2404-fcfb-4b73-8acd-b1b08da3749d");
    /// Cook target and state, written by the Thermomix. Never written by Rotisseur (§ 4.7).
    pub const ESTIMATOR_COOK_SETUP: Uuid = uuid!("42b01798-5e6e-49dd-9a30-2bd98eaa95d5");
    /// Cook status with the remaining time, every ≈ 1 s (§ 4.2).
    pub const ESTIMATOR_COOK_STATUS: Uuid = uuid!("eebdfbf7-3125-495f-9a70-7e36799c9a65");

    /// Characteristic names, for diagnostics and recorded fixtures.
    pub const NAMES: [(&str, Uuid); 8] = [
        ("ProbeTemp", PROBE_TEMP),
        ("ProbeBattery", PROBE_BATTERY),
        ("M+Battery", CHARGER_BATTERY),
        ("StatusCmd", STATUS_CMD),
        ("ProbeRssi", PROBE_RSSI),
        ("ChargerTemp", CHARGER_TEMP),
        ("EstimatorCookSetup", ESTIMATOR_COOK_SETUP),
        ("EstimatorCookStatus", ESTIMATOR_COOK_STATUS),
    ];

    /// The characteristic called `name`, if the driver knows it.
    #[must_use]
    pub fn named(name: &str) -> Option<Uuid> {
        NAMES.iter().find(|(n, _)| *n == name).map(|(_, uuid)| *uuid)
    }
}

const fn on_service(characteristic: Uuid) -> CharacteristicId {
    CharacteristicId { service: SERVICE, characteristic }
}

/// Subscribes to the setup and the charger battery before reading them, so that no change falls
/// between a read and the first notification; reads them before the status subscription, so that
/// the target and the docking state are known before the first status.
const CONNECTION_SCRIPT: [GattOperation; 6] = [
    GattOperation::Subscribe(on_service(characteristic::ESTIMATOR_COOK_SETUP)),
    GattOperation::Subscribe(on_service(characteristic::CHARGER_BATTERY)),
    GattOperation::Read(on_service(characteristic::ESTIMATOR_COOK_SETUP)),
    GattOperation::Read(on_service(characteristic::CHARGER_BATTERY)),
    GattOperation::Subscribe(on_service(characteristic::ESTIMATOR_COOK_STATUS)),
    GattOperation::Subscribe(on_service(characteristic::PROBE_TEMP)),
];

/// Battery is withheld: its scale is still a hypothesis (§ 4.4).
const CAPABILITIES: Capabilities = Capabilities::NONE
    .with(Capability::Core)
    .with(Capability::Ambient)
    .with(Capability::Target)
    .with(Capability::RemainingTime)
    .with(Capability::ElapsedTime)
    .with(Capability::Signal);

/// The Thermomix Sensor driver.
#[derive(Debug, Clone, Copy, Default)]
pub struct ThermomixSensor;

impl Driver for ThermomixSensor {
    type Session = ThermomixSensorSession;

    fn key(&self) -> &'static str {
        "thermomix-sensor"
    }

    fn name(&self) -> &'static str {
        "Thermomix Sensor"
    }

    fn short_name(&self) -> &'static str {
        "Thermomix"
    }

    fn capabilities(&self) -> Capabilities {
        CAPABILITIES
    }

    fn discovery_filter(&self) -> DiscoveryFilter {
        DISCOVERY_FILTER
    }

    fn connection_script(&self) -> &'static [GattOperation] {
        &CONNECTION_SCRIPT
    }

    fn characteristic_names(&self) -> &'static [(&'static str, Uuid)] {
        &characteristic::NAMES
    }

    fn frame_content(&self, characteristic: Uuid) -> Option<FrameContent> {
        match characteristic {
            characteristic::PROBE_TEMP => Some(FrameContent::Temperatures),
            characteristic::ESTIMATOR_COOK_STATUS => Some(FrameContent::CookStatus),
            characteristic::ESTIMATOR_COOK_SETUP => Some(FrameContent::CookSetup),
            // The charger's battery, and whether the probe is docked (§ 4.4, § 4.5).
            characteristic::CHARGER_BATTERY => Some(FrameContent::Battery),
            _ => None,
        }
    }

    fn silent_after_millis(&self) -> u64 {
        SILENT_AFTER_MILLIS
    }

    fn open_session(&self) -> ThermomixSensorSession {
        ThermomixSensorSession::default()
    }
}

/// CRC-16/XMODEM: polynomial 0x1021, initial value 0, no reflection, no final XOR (§ 4.2).
/// Computed bit by bit: a lookup table would add 512 bytes to a microcontroller's firmware for a
/// 29-byte frame each second.
const CRC: Crc<u16, NoTable> = Crc::<u16, NoTable>::new(&CRC_16_XMODEM);

/// The CRC-16/XMODEM of `data`, as status frames carry it (§ 4.2).
#[must_use]
pub const fn crc16_xmodem(data: &[u8]) -> u16 {
    CRC.checksum(data)
}

const STATUS_LEN: usize = 31;
const SETUP_LEN: usize = 7;
const PROBE_TEMP_LEN: usize = 12;
const CHARGER_BATTERY_LEN: usize = 3;
const NO_ESTIMATE: u32 = 0xFFFF_FFFF;

/// Byte 0 of a status frame when the charger has lost the probe and repeats its last values
/// (§ 4.2).
const PROBE_OUT_OF_REACH: u8 = 0x01;

/// Time without a valid `EstimatorCookStatus` frame after which temperatures come from
/// `ProbeTemp` again. Status frames come about every second; the recordings never go 1.2 s
/// without one.
const STATUS_TIMEOUT_MILLIS: u64 = 5_000;

/// The silence threshold: a choice, not a protocol fact. Status frames come about every second and
/// temperature frames about every 2 s (§ 4.1, § 4.2). In the recordings, the longest gap between
/// two new readings, as this driver records them, is 1.32 s in the TM7 cook, 4.05 s in the desk
/// session, and 1.08 s outside the loss in the out-of-reach recording: 10 s is more than twice the
/// worst, and under the gateway's 30 s watchdog. Should status frames stop while temperature
/// frames go on, readings would pause for [`STATUS_TIMEOUT_MILLIS`] plus one temperature interval:
/// up to 9.98 s with the longest recorded one (4.98 s), still under it. A hypothesis: no recording
/// shows status frames stopping. The threshold also counts from a connection's opening, before
/// its connection script has run: in the TM7 cook, the first reading came about 5 s after the
/// Mac connected (T+0:30 in its research log, first `ProbeTemp` at 35.1 s). A hypothesis too:
/// one rough measurement, on one client.
const SILENT_AFTER_MILLIS: u64 = 10_000;

fn exact<const N: usize>(value: &[u8]) -> Result<&[u8; N], FrameError> {
    value.try_into().map_err(|_| FrameError::WrongLength { expected: N, actual: value.len() })
}

/// A temperature as frames carry it: signed little-endian, in 1/32 °C (§ 4.1).
///
/// The decoders index their fixed-size frame with constant offsets, and split it with array
/// patterns rather than ranges: an index past the end of the frame fails to compile, and none can
/// panic at run time. A range past the end would compile, and panic.
fn celsius(bytes: [u8; 2]) -> f32 {
    f32::from(i16::from_le_bytes(bytes)) / 32.0
}

/// The cook states of § 4.7. States `03` to `05` are not established.
fn cook_state(raw: u8) -> CookState {
    match raw {
        0x00 => CookState::Idle,
        0x01 => CookState::TargetSet,
        0x02 => CookState::Cooking,
        0x06 => CookState::TargetReached,
        _ => CookState::Unknown { raw: u32::from(raw) },
    }
}

/// The target of a cook in `state`. Once a cook ends, the setup keeps its target in the idle state,
/// where it no longer applies (§ 4.7).
fn target_in(state: CookState, target_celsius: Option<f32>) -> Option<f32> {
    if state == CookState::Idle { None } else { target_celsius }
}

/// One connection to a charger.
#[derive(Debug, Clone, Default)]
pub struct ThermomixSensorSession {
    snapshot: Snapshot,
    /// When the last valid `EstimatorCookStatus` frame arrived. While it is recent, temperatures
    /// and the cook state come from status frames only (§ 4.1, § 4.2).
    last_status_at: Option<Timestamp>,
    target_celsius: Option<f32>,
}

impl ThermomixSensorSession {
    fn status_current(&self, at: Timestamp) -> bool {
        self.last_status_at.is_some_and(|last| at.millis_since(last) < STATUS_TIMEOUT_MILLIS)
    }

    fn record_temperatures(&mut self, core: f32, ambient: f32, at: Timestamp) {
        let channels = &mut self.snapshot.channels;
        channels.set(Channel {
            kind: ChannelKind::Core,
            celsius: core,
            measured_by_probe: true,
            received_at: at,
        });
        channels.set(Channel {
            kind: ChannelKind::Ambient,
            celsius: ambient,
            measured_by_probe: true,
            received_at: at,
        });
    }

    fn on_status(&mut self, value: &[u8], at: Timestamp) -> Result<(), FrameError> {
        let frame = exact::<STATUS_LEN>(value)?;
        let [body @ .., crc_low, crc_high] = frame;
        if crc16_xmodem(body) != u16::from_le_bytes([*crc_low, *crc_high]) {
            return Err(FrameError::BadChecksum);
        }
        // A valid status frame, even one that brings no reading, holds off the `ProbeTemp`
        // fallback.
        self.last_status_at = Some(at);
        if frame[0] == PROBE_OUT_OF_REACH {
            // The values it repeats are no longer heard from the probe: no reading, no signal, and
            // the cook status as last reported.
            self.snapshot.signal_dbm = None;
            return Ok(());
        }
        let state = cook_state(frame[1]);
        // 0 in the idle state means none; only cooking and target reached carry an estimate.
        let remaining = u32::from_le_bytes([frame[10], frame[11], frame[12], frame[13]]);
        let remaining_seconds = match state {
            CookState::Cooking | CookState::TargetReached if remaining != NO_ESTIMATE => {
                Some(remaining)
            }
            _ => None,
        };
        // Signed: negative means none, before cooking and after a reset.
        let elapsed = i32::from_le_bytes([frame[18], frame[19], frame[20], frame[21]]);
        let elapsed_cooking_seconds = u32::try_from(elapsed).ok();
        self.record_temperatures(celsius([frame[2], frame[3]]), celsius([frame[4], frame[5]]), at);
        self.snapshot.cook = Some(CookStatus {
            state,
            target_celsius: target_in(state, self.target_celsius),
            remaining_seconds,
            elapsed_cooking_seconds,
        });
        self.snapshot.signal_dbm = Some(i8::from_le_bytes([frame[28]]));
        Ok(())
    }

    fn on_probe_temp(&mut self, value: &[u8], at: Timestamp) -> Result<(), FrameError> {
        let frame = exact::<PROBE_TEMP_LEN>(value)?;
        if !self.status_current(at) {
            self.record_temperatures(
                celsius([frame[0], frame[1]]),
                celsius([frame[10], frame[11]]),
                at,
            );
            // The signal comes from status frames only: without them it is no longer known.
            self.snapshot.signal_dbm = None;
        }
        Ok(())
    }

    fn on_setup(&mut self, value: &[u8], at: Timestamp) -> Result<(), FrameError> {
        let frame = exact::<SETUP_LEN>(value)?;
        let state = cook_state(frame[0]);
        // Read at rest, the setup holds zeros. Once a cook ends, it keeps the last target, which
        // no longer applies: forgotten, so that the next cook shows none until its own setup.
        let raw = i16::from_le_bytes([frame[1], frame[2]]);
        self.target_celsius = (state != CookState::Idle && raw != 0).then(|| f32::from(raw) / 32.0);
        let status_current = self.status_current(at);
        match &mut self.snapshot.cook {
            // Status frames carry the state; the setup only brings the target.
            Some(cook) if status_current || cook.state == state => {
                cook.target_celsius = target_in(cook.state, self.target_celsius);
            }
            // Before the first status, or once they stop: byte 0 holds the same state (§ 4.7),
            // and the values of another state no longer hold.
            _ => {
                self.snapshot.cook = Some(CookStatus {
                    state,
                    target_celsius: target_in(state, self.target_celsius),
                    remaining_seconds: None,
                    elapsed_cooking_seconds: None,
                });
            }
        }
        Ok(())
    }

    fn on_charger_battery(&mut self, value: &[u8]) -> Result<(), FrameError> {
        let frame = exact::<CHARGER_BATTERY_LEN>(value)?;
        // Byte 2: 0x0f with the probe out, 0x80 then 0x85 once it is back in (§ 4.4, § 4.5).
        self.snapshot.docked = Some(frame[2] & 0x80 != 0);
        Ok(())
    }
}

impl Session for ThermomixSensorSession {
    fn on_frame(
        &mut self,
        characteristic: Uuid,
        value: &[u8],
        at: Timestamp,
    ) -> Result<(), FrameError> {
        match characteristic {
            characteristic::ESTIMATOR_COOK_STATUS => self.on_status(value, at),
            characteristic::PROBE_TEMP => self.on_probe_temp(value, at),
            characteristic::ESTIMATOR_COOK_SETUP => self.on_setup(value, at),
            characteristic::CHARGER_BATTERY => self.on_charger_battery(value),
            _ => Ok(()),
        }
    }

    fn on_disconnected(&mut self, _at: Timestamp) -> Disconnection {
        // The charger closes the link about 5.5 s after the probe is docked (§ 4.5).
        if self.snapshot.docked == Some(true) {
            Disconnection::ProbeDocked
        } else {
            Disconnection::Lost
        }
    }

    fn snapshot(&self) -> &Snapshot {
        &self.snapshot
    }
}

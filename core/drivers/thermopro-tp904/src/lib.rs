//! ThermoPro TP904 driver: reads the temperatures of its two wired probes.
//!
//! Every format comes from the "Frames" section of `probes/thermopro-tp904/README.md`.
//!
//! The TP904 sends no reading until a client writes a login to it: the connection script
//! subscribes, then writes the one login the README documents, and nothing else. A TP904 that
//! refuses it says so in its answer: the session reports the refusal, and the end of the
//! connection as [`Disconnection::LoginRefused`] rather than a lost link.

#![no_std]

use rotisseur_domain::driver::{
    CharacteristicId, Disconnection, DiscoveryCondition, DiscoveryFilter, DiscoveryRule, Driver,
    FrameContent, FrameError, GattOperation, Session, Uuid, uuid,
};
use rotisseur_domain::model::{
    Capabilities, Capability, Channel, ChannelKind, Channels, Snapshot, Timestamp,
};

/// The service that holds both characteristics. The TP904 sends it in its scan response only.
pub const SERVICE: Uuid = uuid!("1086fff0-3343-4817-8bb2-b32206336ce8");

/// The name the TP904 advertises in its advertising packet, which passive scanners receive.
pub const LOCAL_NAME: &str = "TP904";

const DISCOVERY_FILTER: DiscoveryFilter = DiscoveryFilter {
    rules: &[DiscoveryRule { conditions: &[DiscoveryCondition::LocalName(LOCAL_NAME)] }],
};

/// Characteristics of the TP904's service. They carry no descriptor names: recorded fixtures name
/// them by their short form.
pub mod characteristic {
    use rotisseur_domain::driver::{Uuid, uuid};

    /// Commands from the client: read and write. The driver writes the login to it, once.
    pub const COMMAND: Uuid = uuid!("1086fff1-3343-4817-8bb2-b32206336ce8");
    /// Answers to commands, and the readings the TP904 pushes once logged in: notify.
    pub const REPLY: Uuid = uuid!("1086fff2-3343-4817-8bb2-b32206336ce8");

    /// Characteristic names, for diagnostics and recorded fixtures.
    pub const NAMES: [(&str, Uuid); 2] = [("fff1", COMMAND), ("fff2", REPLY)];

    /// The characteristic called `name`, if the driver knows it.
    #[must_use]
    pub fn named(name: &str) -> Option<Uuid> {
        NAMES.iter().find(|(n, _)| *n == name).map(|(_, uuid)| *uuid)
    }
}

const fn on_service(characteristic: Uuid) -> CharacteristicId {
    CharacteristicId { service: SERVICE, characteristic }
}

/// The login, command `01` with nine payload bytes: the one the vendor app wrote in a recorded
/// session. The TP904 answers `01 02 0A 26 33` and starts pushing readings; it still accepts it
/// after being switched off and on. Whether another TP904 accepts it is not known.
const LOGIN: [u8; 12] = [0x01, 0x09, 0xB8, 0x3C, 0xDA, 0xE8, 0x51, 0x9D, 0xE7, 0x29, 0xF8, 0xB6];

/// Subscribes to the answers, then writes the login: the TP904's only write.
const CONNECTION_SCRIPT: [GattOperation; 2] = [
    GattOperation::Subscribe(on_service(characteristic::REPLY)),
    GattOperation::Write(on_service(characteristic::COMMAND), &LOGIN),
];

/// Probe 1 is the core, probe 2 the ambient (D-144). Battery is withheld: no recording
/// establishes its scale.
const CAPABILITIES: Capabilities =
    Capabilities::NONE.with(Capability::Core).with(Capability::Ambient);

/// The silence threshold: a choice, not a protocol fact. With the login alone, the first reading
/// came 0.8 s after it, then every 1.5 s for 240 s. After the app's longer command sequence, they
/// came mostly every 0.8 to 2.0 s, with two gaps of 7.6 s and 18.0 s that may be the bench's.
/// 25 s clears the longest, and stays under the gateway's 30 s watchdog. A hypothesis: two
/// recordings, on one client.
const SILENT_AFTER_MILLIS: u64 = 25_000;

/// The ThermoPro TP904 driver.
#[derive(Debug, Clone, Copy, Default)]
pub struct ThermoproTp904;

impl Driver for ThermoproTp904 {
    type Session = ThermoproTp904Session;

    fn key(&self) -> &'static str {
        "thermopro-tp904"
    }

    fn name(&self) -> &'static str {
        "ThermoPro TP904"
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
        // REPLY is the one characteristic decoded: it carries the readings, and the answers to
        // commands, which are frames of the same format. COMMAND is only written to.
        (characteristic == characteristic::REPLY).then_some(FrameContent::Temperatures)
    }

    fn silent_after_millis(&self) -> u64 {
        SILENT_AFTER_MILLIS
    }

    fn open_session(&self) -> ThermoproTp904Session {
        ThermoproTp904Session::default()
    }
}

/// The command byte of the login, and of the TP904's answer to it.
const LOGIN_COMMAND: u8 = 0x01;
/// The first byte of the answer to an accepted login: `01 02 0A 26 33`.
const LOGIN_ACCEPTED: u8 = 0x0A;
/// The first byte of the answer to a refused login: `01 02 0F 26 38`, recorded for a login of
/// nine zero bytes, after which no reading came. That `0F` means "refused" is a hypothesis: one
/// recording, and any other first byte is left alone.
const LOGIN_REFUSED: u8 = 0x0F;

/// The command byte of the frame that carries the probe temperatures.
const TEMPERATURES: u8 = 0x30;
/// Its payload: three bytes not understood, then six probe slots of two bytes.
const TEMPERATURES_LEN: usize = 15;
/// A slot with no probe plugged in.
const EMPTY_SLOT: [u8; 2] = [0xFF, 0xFF];

/// A frame's command and payload, once its length and checksum are checked.
///
/// A frame is `command, length, payload, checksum`, the checksum being the sum of the bytes before
/// it modulo 256. Notifications always come as 20 bytes: what follows the checksum is left over
/// from an earlier frame, and is ignored.
fn frame(value: &[u8]) -> Result<(u8, &[u8]), FrameError> {
    let [command, raw_len, rest @ ..] = value else {
        return Err(FrameError::WrongLength { expected: 3, actual: value.len() });
    };
    let len = usize::from(*raw_len);
    let wrong_length = FrameError::WrongLength { expected: len + 3, actual: value.len() };
    let (payload, rest) = rest.split_at_checked(len).ok_or(wrong_length)?;
    let [checksum, ..] = rest else { return Err(wrong_length) };
    let sum =
        [*command, *raw_len].iter().chain(payload).fold(0_u8, |sum, byte| sum.wrapping_add(*byte));
    if sum == *checksum { Ok((*command, payload)) } else { Err(FrameError::BadChecksum) }
}

/// A probe slot: four binary-coded decimal digits, in tenths of a degree Celsius. `None` for an
/// empty slot, and for any value that is not four decimal digits, whose meaning is not established
/// (negative temperatures among them).
///
/// Four nibbles do not warrant a crate: the BCD crates convert whole integers, not a fixed-point
/// pair of bytes, and none is `no_std` without allocation.
fn celsius(slot: [u8; 2]) -> Option<f32> {
    if slot == EMPTY_SLOT {
        return None;
    }
    let mut tenths: u16 = 0;
    for nibble in slot.iter().flat_map(|byte| [byte >> 4, byte & 0x0F]) {
        if nibble > 9 {
            return None;
        }
        tenths = tenths * 10 + u16::from(nibble);
    }
    Some(f32::from(tenths) / 10.0)
}

/// One connection to a TP904.
#[derive(Debug, Clone, Default)]
pub struct ThermoproTp904Session {
    snapshot: Snapshot,
}

impl ThermoproTp904Session {
    fn on_login_answer(&mut self, payload: &[u8]) {
        match payload.first() {
            Some(&LOGIN_REFUSED) => self.snapshot.login_refused = true,
            Some(&LOGIN_ACCEPTED) => self.snapshot.login_refused = false,
            _ => {}
        }
    }

    fn on_temperatures(&mut self, payload: &[u8], at: Timestamp) -> Result<(), FrameError> {
        let payload: &[u8; TEMPERATURES_LEN] = payload.try_into().map_err(|_| {
            FrameError::WrongLength { expected: TEMPERATURES_LEN + 3, actual: payload.len() + 3 }
        })?;
        // Slots 3 to 6 stay empty on a TP904, which has two probes.
        let [_, _, _, p1_high, p1_low, p2_high, p2_low, ..] = *payload;
        // Rebuilt from each frame: an unplugged probe's channel goes, rather than keep its last
        // value.
        let mut channels = Channels::default();
        // Probe 1 goes into the food; probe 2 measures the air around it, on the rack (D-144).
        let slots =
            [(ChannelKind::Core, [p1_high, p1_low]), (ChannelKind::Ambient, [p2_high, p2_low])];
        for (kind, slot) in slots {
            if let Some(celsius) = celsius(slot) {
                channels.set(Channel { kind, celsius, measured_by_probe: true, received_at: at });
            }
        }
        self.snapshot.channels = channels;
        Ok(())
    }
}

impl Session for ThermoproTp904Session {
    fn on_frame(
        &mut self,
        characteristic: Uuid,
        value: &[u8],
        at: Timestamp,
    ) -> Result<(), FrameError> {
        if characteristic != characteristic::REPLY {
            return Ok(());
        }
        match frame(value)? {
            (TEMPERATURES, payload) => self.on_temperatures(payload, at),
            (LOGIN_COMMAND, payload) => {
                self.on_login_answer(payload);
                Ok(())
            }
            // Answers to other commands: checked, and not used.
            _ => Ok(()),
        }
    }

    fn on_disconnected(&mut self, _at: Timestamp) -> Disconnection {
        // No charger to dock in: a closed link is a lost probe, unless the TP904 refused the login.
        if self.snapshot.login_refused { Disconnection::LoginRefused } else { Disconnection::Lost }
    }

    fn snapshot(&self) -> &Snapshot {
        &self.snapshot
    }
}

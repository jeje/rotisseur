//! The latest values known for one probe, as a session reports them.

use rotisseur_core::model;

/// What a temperature channel measures.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum ChannelKind {
    /// Inside the food, at the probe's internal sensor.
    Core,
    /// Around the food: the probe's ceramic end on the Thermomix Sensor, which lags far behind
    /// the oven, or a second probe beside the food. Never the oven temperature.
    Ambient,
    /// The oven air, measured by a device in the oven.
    OvenAir,
}

/// One temperature reading.
#[derive(Debug, Clone, Copy, PartialEq, uniffi::Record)]
pub struct Channel {
    /// What the reading measures.
    pub kind: ChannelKind,
    /// Degrees Celsius.
    pub celsius: f32,
    /// Measured by the probe itself. An ambient channel measured by the probe is not the oven
    /// temperature, and no client may present it as such.
    pub measured_by_probe: bool,
    /// When the reading was received: the time the client gave with the frame that carried it.
    pub received_at_millis: u64,
}

/// Where a cook stands.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum CookState {
    /// No cook set.
    Idle,
    /// Target set, the cook has not started.
    TargetSet,
    /// Cooking towards the target.
    Cooking,
    /// The core reached the target.
    TargetReached,
    /// Resting after the heat.
    Resting,
    /// The cook is over.
    Ended,
    /// A state value no driver mapping knows, kept for diagnostics.
    Unknown {
        /// The value the probe sent.
        raw: u32,
    },
}

/// The cook a probe follows, when the probe reports one.
#[derive(Debug, Clone, Copy, PartialEq, uniffi::Record)]
pub struct CookStatus {
    /// Where the cook stands.
    pub state: CookState,
    /// Target core temperature, in degrees Celsius.
    pub target_celsius: Option<f32>,
    /// Remaining time estimated by the probe, in seconds. `None` while there is no estimate:
    /// never zero for "unknown".
    pub remaining_seconds: Option<u32>,
    /// Time since the cook entered the cooking state, in seconds.
    pub elapsed_cooking_seconds: Option<u32>,
}

/// The latest values known for one probe.
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct Snapshot {
    /// Temperature readings, at most one per kind, in display order.
    pub channels: Vec<Channel>,
    /// The cook, if the probe reports one.
    pub cook: Option<CookStatus>,
    /// Probe battery, in percent.
    pub battery_percent: Option<u8>,
    /// Strength of the probe's radio link, in dBm.
    pub signal_dbm: Option<i8>,
    /// Whether the probe is back in its charger, once the charger has said.
    pub docked: Option<bool>,
    /// Whether the device refused the login its driver wrote on this connection: no reading
    /// will come on it. Always false for a driver that writes no login.
    pub login_refused: bool,
}

impl From<model::ChannelKind> for ChannelKind {
    fn from(value: model::ChannelKind) -> Self {
        match value {
            model::ChannelKind::Core => Self::Core,
            model::ChannelKind::Ambient => Self::Ambient,
            model::ChannelKind::OvenAir => Self::OvenAir,
        }
    }
}

impl From<model::Channel> for Channel {
    fn from(value: model::Channel) -> Self {
        let model::Channel { kind, celsius, measured_by_probe, received_at } = value;
        Self {
            kind: kind.into(),
            celsius,
            measured_by_probe,
            received_at_millis: received_at.millis(),
        }
    }
}

impl From<model::CookState> for CookState {
    fn from(value: model::CookState) -> Self {
        match value {
            model::CookState::Idle => Self::Idle,
            model::CookState::TargetSet => Self::TargetSet,
            model::CookState::Cooking => Self::Cooking,
            model::CookState::TargetReached => Self::TargetReached,
            model::CookState::Resting => Self::Resting,
            model::CookState::Ended => Self::Ended,
            model::CookState::Unknown { raw } => Self::Unknown { raw },
        }
    }
}

impl From<model::CookStatus> for CookStatus {
    fn from(value: model::CookStatus) -> Self {
        let model::CookStatus { state, target_celsius, remaining_seconds, elapsed_cooking_seconds } =
            value;
        Self { state: state.into(), target_celsius, remaining_seconds, elapsed_cooking_seconds }
    }
}

impl From<&model::Snapshot> for Snapshot {
    fn from(value: &model::Snapshot) -> Self {
        let model::Snapshot { channels, cook, battery_percent, signal_dbm, docked, login_refused } =
            *value;
        Self {
            channels: channels.iter().map(Channel::from).collect(),
            cook: cook.map(CookStatus::from),
            battery_percent,
            signal_dbm,
            docked,
            login_refused,
        }
    }
}

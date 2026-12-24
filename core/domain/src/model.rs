//! Brand-free description of a probe: its readings, its cook status and what it can provide.
//!
//! Every client shows and forwards these values, whatever the probe. Drivers fill them in; this
//! module depends on none of them.

/// A point in time, in milliseconds on the client's monotonic clock: one that never goes back
/// nor jumps, such as the time since the device started. A wall clock can be set or synchronised
/// during a cook, and would freeze or empty a countdown: clients never pass it.
///
/// Durations between two timestamps only make sense on the same clock. A client shows a timestamp
/// as a time of day at the edge: its wall-clock time now, plus the duration until the timestamp.
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Default)]
pub struct Timestamp(u64);

impl Timestamp {
    /// A timestamp `millis` milliseconds after the clock's origin.
    #[must_use]
    pub const fn from_millis(millis: u64) -> Self {
        Self(millis)
    }

    /// Milliseconds since the clock's origin.
    #[must_use]
    pub const fn millis(self) -> u64 {
        self.0
    }

    /// This timestamp moved forward by `millis` milliseconds.
    #[must_use]
    pub const fn plus_millis(self, millis: u64) -> Self {
        Self(self.0.saturating_add(millis))
    }

    /// Milliseconds from `earlier` to this timestamp, zero if `earlier` is later.
    #[must_use]
    pub const fn millis_since(self, earlier: Self) -> u64 {
        self.0.saturating_sub(earlier.0)
    }
}

/// What a temperature channel measures.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum ChannelKind {
    /// Inside the food, at the probe's internal sensor.
    Core,
    /// Around the food: the probe's ceramic end on the Thermomix Sensor, which lags far behind
    /// the oven, or a second probe beside the food. Never the oven temperature.
    Ambient,
    /// The oven air, measured by a device in the oven.
    OvenAir,
}

impl ChannelKind {
    /// Every kind, in display order.
    pub const ALL: [Self; 3] = [Self::Core, Self::Ambient, Self::OvenAir];
}

/// One temperature reading.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Channel {
    /// What the reading measures.
    pub kind: ChannelKind,
    /// Degrees Celsius.
    pub celsius: f32,
    /// Measured by the probe itself. An ambient channel measured by the probe is not the oven
    /// temperature, and no client may present it as such.
    pub measured_by_probe: bool,
    /// When the reading was received.
    pub received_at: Timestamp,
}

/// The temperature channels of a probe: at most one reading per kind, one field per kind.
#[derive(Debug, Clone, Copy, PartialEq, Default)]
pub struct Channels {
    core: Option<Channel>,
    ambient: Option<Channel>,
    oven_air: Option<Channel>,
}

impl Channels {
    /// The latest reading of a kind, if the probe has sent one.
    #[must_use]
    pub const fn get(&self, kind: ChannelKind) -> Option<Channel> {
        match kind {
            ChannelKind::Core => self.core,
            ChannelKind::Ambient => self.ambient,
            ChannelKind::OvenAir => self.oven_air,
        }
    }

    /// Records a reading, replacing the previous one of the same kind.
    pub const fn set(&mut self, channel: Channel) {
        let slot = match channel.kind {
            ChannelKind::Core => &mut self.core,
            ChannelKind::Ambient => &mut self.ambient,
            ChannelKind::OvenAir => &mut self.oven_air,
        };
        *slot = Some(channel);
    }

    /// Every reading, in display order.
    pub fn iter(&self) -> impl Iterator<Item = Channel> + use<> {
        [self.core, self.ambient, self.oven_air].into_iter().flatten()
    }
}

/// Where a cook stands.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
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

impl CookState {
    /// Whether this state says that the cook has reached its target, for a client that follows
    /// the states one after the other and holds the answer the states before gave:
    ///
    /// - `Some(true)` for target reached;
    /// - `Some(false)` for idle, target set and cooking: a new cook, or one taken back to cooking,
    ///   has not reached its target yet;
    /// - `None` for resting, ended and unknown, which keep the answer the states before gave: a
    ///   cook that reached its target stays done through what follows it.
    ///
    /// The display shows a cook done and the alert fires on the same rule.
    #[must_use]
    pub const fn target_reached(self) -> Option<bool> {
        match self {
            Self::TargetReached => Some(true),
            Self::Idle | Self::TargetSet | Self::Cooking => Some(false),
            Self::Resting | Self::Ended | Self::Unknown { .. } => None,
        }
    }
}

/// The cook a probe follows, when the probe reports one.
#[derive(Debug, Clone, Copy, PartialEq)]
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
#[derive(Debug, Clone, Copy, PartialEq, Default)]
pub struct Snapshot {
    /// Temperature readings.
    pub channels: Channels,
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

impl Snapshot {
    /// `fresh` laid over these values, one value at a time: each value `fresh` lacks keeps this
    /// snapshot's. A client that shows a new connection's values over the last one's never blanks
    /// a value before the new connection has reported its own.
    #[must_use]
    pub fn laid_over(self, fresh: &Self) -> Self {
        let mut shown = self;
        for channel in fresh.channels.iter() {
            shown.channels.set(channel);
        }
        shown.cook = fresh.cook.or(self.cook);
        shown.battery_percent = fresh.battery_percent.or(self.battery_percent);
        shown.signal_dbm = fresh.signal_dbm.or(self.signal_dbm);
        shown.docked = fresh.docked.or(self.docked);
        shown
    }
}

/// A value a probe can provide. Core temperature is always provided.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum Capability {
    /// Core temperature.
    Core,
    /// Ambient temperature, around the food.
    Ambient,
    /// Target core temperature.
    Target,
    /// Remaining time, estimated by the probe.
    RemainingTime,
    /// Elapsed cooking time.
    ElapsedTime,
    /// Battery level.
    Battery,
    /// Radio signal strength.
    Signal,
}

impl Capability {
    /// Every capability, in display order.
    pub const ALL: [Self; 7] = [
        Self::Core,
        Self::Ambient,
        Self::Target,
        Self::RemainingTime,
        Self::ElapsedTime,
        Self::Battery,
        Self::Signal,
    ];

    const fn bit(self) -> u16 {
        1 << match self {
            Self::Core => 0,
            Self::Ambient => 1,
            Self::Target => 2,
            Self::RemainingTime => 3,
            Self::ElapsedTime => 4,
            Self::Battery => 5,
            Self::Signal => 6,
        }
    }
}

/// The values a driver declares its probe provides. A driver declares a value only once its
/// scale is established, so that clients hide what a probe cannot provide.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Default)]
pub struct Capabilities(u16);

impl Capabilities {
    /// No capability.
    pub const NONE: Self = Self(0);

    /// These capabilities and `capability`.
    #[must_use]
    pub const fn with(self, capability: Capability) -> Self {
        Self(self.0 | capability.bit())
    }

    /// Whether `capability` is declared.
    #[must_use]
    pub const fn contains(self, capability: Capability) -> bool {
        self.0 & capability.bit() != 0
    }

    /// Every declared capability, in display order.
    pub fn iter(self) -> impl Iterator<Item = Capability> {
        Capability::ALL.into_iter().filter(move |c| self.contains(*c))
    }
}

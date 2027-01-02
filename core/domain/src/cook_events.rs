//! When a cook calls for attention, decided once for every client: the target reached, the probe
//! lost and found again, and the cook ended with its summary. Each client only decides how to
//! alert.
//!
//! The client gives [`CookEvents::on_snapshot`] the session's snapshot after each frame, once it
//! has fed its [`LinkTracker`], and calls [`CookEvents::tick`] on the timer it already runs: once
//! the probe goes quiet, only the timer brings the time. Each call returns the events it raised,
//! each event once, so that no client keeps flags of its own.
//!
//! - **Target reached**: the cook state reaches the target, by the rule the display follows
//!   ([`CookState::target_reached`]). A cook taken back to cooking alerts again.
//! - **Probe lost**: during a cook under way, from its target being set until it is idle or ended,
//!   the probe has gone unheard for more than [`PROBE_LOST_AFTER_MILLIS`], and is not docked. A
//!   probe taken out of its charger has that long to be heard before it is lost.
//!   **Probe found**: it is heard again, docked, or its cook is over, so that the client withdraws
//!   its alert.
//! - **Cook ended**: a cook that started cooking turns idle or ended, with its [`CookSummary`].
//!   Once ended, the cook stays over until it is idle, set or cooking again.
//!
//! The time to target of the cook under way is also there to read, once known
//! ([`CookEvents::time_to_target_seconds`]): a client shows it at the target.
//!
//! The rules read the snapshot and the link only, and name no driver. They run on the times the
//! client gives, never on a clock of their own. Those come from a monotonic clock (see
//! [`Timestamp`]).

use crate::link::{LinkState, LinkTracker};
use crate::model::{ChannelKind, CookState, CookStatus, Snapshot, Timestamp};

/// How long the probe may go unheard during a cook before the probe-lost event, in milliseconds:
/// how long a person can be left unaware, the same for every probe.
pub const PROBE_LOST_AFTER_MILLIS: u64 = 60 * 1000;

/// A moment of a cook that calls for attention.
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum CookEvent {
    /// The cook reached its target.
    TargetReached,
    /// The probe has gone unheard for more than [`PROBE_LOST_AFTER_MILLIS`] during a cook under
    /// way, and is not docked: counted from when it was last heard, when the cook was first
    /// reported, or when it was last found docked, the latest of them.
    ProbeLost,
    /// After a probe-lost event, the probe is heard again, docked, or its cook is no longer under
    /// way: the client withdraws its alert.
    ProbeFound,
    /// A cook that started cooking turned idle or ended.
    CookEnded(CookSummary),
}

/// What a cook came to, handed out when it ends.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct CookSummary {
    /// The last target the cook reported, in degrees Celsius: the status that ends a cook may
    /// report none.
    pub target_celsius: Option<f32>,
    /// Whether the cook was done when it ended, by the rule the display follows: it reached its
    /// target, and was not taken back to cooking since.
    pub target_reached: bool,
    /// The probe's count from the start of cooking to the target, in seconds: given only when
    /// the cook was seen going from cooking to target reached, the last time it did, since the
    /// probe's count goes on after the target.
    pub time_to_target_seconds: Option<u32>,
    /// The highest core temperature received from the start of cooking to the end, in degrees
    /// Celsius: the last one tells little, once the probe is out of the food.
    pub peak_core_celsius: Option<f32>,
}

/// The cook under way, from its target being set until it is idle or ended.
#[derive(Debug, Clone, Copy)]
struct Cook {
    /// When the first snapshot that reported it was given: the silence counts from then at the
    /// earliest, unless the probe was heard or found docked later.
    seen_at: Timestamp,
    /// The cook went to cooking, and no status in the target reached state has given the probe's
    /// count since: the time to target waits for one.
    timing_to_target: bool,
    /// When a state of cooking, target reached or resting was first given: the peak core counts
    /// the readings received from then on.
    started_at: Option<Timestamp>,
    target_celsius: Option<f32>,
    time_to_target_seconds: Option<u32>,
    /// The first core temperature received from the start of cooking on.
    start_core_celsius: Option<f32>,
    peak_core_celsius: Option<f32>,
}

impl Cook {
    const fn new(seen_at: Timestamp) -> Self {
        Self {
            seen_at,
            timing_to_target: false,
            started_at: None,
            target_celsius: None,
            time_to_target_seconds: None,
            start_core_celsius: None,
            peak_core_celsius: None,
        }
    }

    /// Takes a snapshot given at `now` that reports the cook in `status`.
    fn follow(&mut self, status: &CookStatus, snapshot: &Snapshot, now: Timestamp) {
        if let CookState::Cooking | CookState::TargetReached | CookState::Resting = status.state {
            self.started_at.get_or_insert(now);
        }
        if status.target_celsius.is_some() {
            self.target_celsius = status.target_celsius;
        }
        match status.state {
            // Taken back before its target: the time to target goes with the target reached next.
            CookState::TargetSet | CookState::Cooking => {
                self.time_to_target_seconds = None;
                self.timing_to_target = status.state == CookState::Cooking;
            }
            // After a connection gap, the first status is read from the setup and carries no
            // count: the time to target comes with the next one. Any other state, a state not
            // yet understood included, which may follow a target a gap hid, leaves it unknown.
            CookState::TargetReached if self.timing_to_target => {
                if status.elapsed_cooking_seconds.is_some() {
                    self.time_to_target_seconds = status.elapsed_cooking_seconds;
                    self.timing_to_target = false;
                }
            }
            _ => self.timing_to_target = false,
        }
        // A reading the session still holds from before cooking is not part of the cook.
        let core = snapshot.channels.get(ChannelKind::Core);
        if let (Some(started_at), Some(core)) = (self.started_at, core)
            && core.received_at >= started_at
        {
            self.start_core_celsius.get_or_insert(core.celsius);
            self.peak_core_celsius =
                Some(self.peak_core_celsius.map_or(core.celsius, |peak| peak.max(core.celsius)));
        }
    }

    const fn summary(&self, target_reached: bool) -> CookSummary {
        CookSummary {
            target_celsius: self.target_celsius,
            target_reached,
            time_to_target_seconds: self.time_to_target_seconds,
            peak_core_celsius: self.peak_core_celsius,
        }
    }
}

/// Follows one probe's cooks and says when they call for attention.
///
/// The client calls [`on_snapshot`](Self::on_snapshot) with the session's snapshot after each
/// frame, once it has fed `link`, and [`tick`](Self::tick) on its timer, every second for
/// example. It hands on every event a call returns: no later call returns it again.
#[derive(Debug, Clone, Default)]
pub struct CookEvents {
    /// The cook under way, if any.
    cook: Option<Cook>,
    /// The cook is done, by [`CookState::target_reached`]: the next target reached event waits
    /// for a state that clears it. It outlives the cook, as on the display: an ended cook stays
    /// done until a state clears it.
    done: bool,
    /// The cook is over: an ended state came, and no idle, target set or cooking state since. A
    /// target reached or resting state then starts no cook and raises no event.
    ended: bool,
    /// While a probe-lost event is out, when the silence it reports began.
    lost_since: Option<Timestamp>,
    /// The last time a call found the link docked: a probe taken out of its charger is unheard
    /// until its new connection brings a reading, and its silence counts from then at the
    /// earliest.
    docked_at: Option<Timestamp>,
    /// The start core a previous run gave, until the first status: the cook that status reports
    /// takes it if it has already started cooking.
    restored_start_core_celsius: Option<f32>,
}

impl CookEvents {
    /// No cook followed yet: started afresh, as after the app restarts, the tracker judges the
    /// cook from what it receives from then on, so that an alert lost with the app is raised
    /// again once.
    #[must_use]
    pub const fn new() -> Self {
        Self {
            cook: None,
            done: false,
            ended: false,
            lost_since: None,
            docked_at: None,
            restored_start_core_celsius: None,
        }
    }

    /// Restores the start core of the cook a previous run followed, as after the app restarts, in
    /// degrees Celsius: the core it no longer receives. Before any status, the cook the first
    /// status reports takes it if it has already started cooking, the same cook carried on; a cook
    /// first reported set, or no cook, leaves it, and a later one never takes it.
    pub const fn restore_start_core_celsius(&mut self, celsius: f32) {
        self.restored_start_core_celsius = Some(celsius);
    }

    /// Takes the session's snapshot after a frame received at `now`, the time the session was given
    /// for that frame, once `link` has been fed it,
    /// and returns the events it raised, in this order: probe found, target reached, cook ended,
    /// probe lost. A snapshot that reports no cook, such as one from a session just opened,
    /// changes nothing of the cook.
    #[must_use = "each event is handed out once: dropping them loses them"]
    pub fn on_snapshot(
        &mut self,
        snapshot: &Snapshot,
        now: Timestamp,
        link: &LinkTracker,
    ) -> impl Iterator<Item = CookEvent> + use<> {
        let (target_reached, ended) = match &snapshot.cook {
            Some(status) => self.follow(status, snapshot, now),
            None => (None, None),
        };
        // After the cook: a cook that ends withdraws its probe-lost alert.
        let found = self.probe_found(now, link);
        let lost = self.probe_lost(now, link);
        [found, target_reached, ended, lost].into_iter().flatten()
    }

    /// Takes the time `now`, when no frame comes, and returns the events it raised: probe found,
    /// then probe lost.
    #[must_use = "each event is handed out once: dropping them loses them"]
    pub fn tick(
        &mut self,
        now: Timestamp,
        link: &LinkTracker,
    ) -> impl Iterator<Item = CookEvent> + use<> {
        let found = self.probe_found(now, link);
        let lost = self.probe_lost(now, link);
        [found, lost].into_iter().flatten()
    }

    /// Whether a cook is under way, from its target being set until it is idle or ended: once
    /// ended, a target reached or resting state starts no new one. A client that shows an ended
    /// cook's summary lets it give way to a cook under way.
    #[must_use]
    pub const fn cook_under_way(&self) -> bool {
        self.cook.is_some()
    }

    /// The time to target of the cook under way, in seconds, once known: the probe's count when
    /// the cook was seen going from cooking to target reached, the last time it did, as its
    /// summary will give it. A client shows it at the target, before the cook ends.
    #[must_use]
    pub const fn time_to_target_seconds(&self) -> Option<u32> {
        match &self.cook {
            Some(cook) => cook.time_to_target_seconds,
            None => None,
        }
    }

    /// The core temperature at the start of the cook under way, in degrees Celsius, once known:
    /// the first core reading received from the start of cooking on. A client draws the cook's
    /// progress from it to the target.
    #[must_use]
    pub const fn start_core_celsius(&self) -> Option<f32> {
        match &self.cook {
            Some(cook) => cook.start_core_celsius,
            None => None,
        }
    }

    /// Follows the cook through a snapshot that reports it: the target reached and cook ended
    /// events it raised.
    fn follow(
        &mut self,
        status: &CookStatus,
        snapshot: &Snapshot,
        now: Timestamp,
    ) -> (Option<CookEvent>, Option<CookEvent>) {
        let state = status.state;
        let restored = self.restored_start_core_celsius.take();
        let was_done = self.done;
        if let Some(done) = state.target_reached() {
            self.done = done;
        }
        match state {
            CookState::Ended => self.ended = true,
            CookState::Idle | CookState::TargetSet | CookState::Cooking => self.ended = false,
            _ => {}
        }
        let target_reached = (state == CookState::TargetReached && !was_done && !self.ended)
            .then_some(CookEvent::TargetReached);
        let under_way = match state {
            CookState::TargetSet | CookState::Cooking => true,
            CookState::TargetReached | CookState::Resting => !self.ended,
            CookState::Idle | CookState::Ended => false,
            CookState::Unknown { .. } => self.cook.is_some(),
        };
        if under_way && self.cook.is_none() {
            let mut cook = Cook::new(now);
            if let CookState::Cooking | CookState::TargetReached | CookState::Resting = state {
                cook.start_core_celsius = restored;
            }
            self.cook = Some(cook);
        }
        if let Some(cook) = &mut self.cook {
            cook.follow(status, snapshot, now);
        }
        let ended = if under_way {
            None
        } else {
            // Done before this state: idle clears it.
            self.cook
                .take()
                .filter(|cook| cook.started_at.is_some())
                .map(|cook| CookEvent::CookEnded(cook.summary(was_done)))
        };
        (target_reached, ended)
    }

    /// The probe-found event, once `link` has heard the probe after the silence a probe-lost event
    /// reported, or finds it docked at `now`, or the cook is no longer under way.
    fn probe_found(&mut self, now: Timestamp, link: &LinkTracker) -> Option<CookEvent> {
        let since = self.lost_since?;
        let withdrawn = link.last_heard().is_some_and(|heard| heard > since)
            || link.state(now) == LinkState::Docked
            || self.cook.is_none();
        withdrawn.then(|| {
            self.lost_since = None;
            CookEvent::ProbeFound
        })
    }

    /// The probe-lost event, once the probe has gone unheard for more than
    /// [`PROBE_LOST_AFTER_MILLIS`] at `now` during the cook under way, and is not docked. The
    /// silence counts from the latest of when the probe was last heard, when the cook was first
    /// reported, and when the link was last found docked: a probe heard before the cook began,
    /// or taken out of its charger, is not lost at once. A probe that no connection has reached yet
    /// is not lost either: a gateway still gives the last cook of a probe it lost long ago.
    fn probe_lost(&mut self, now: Timestamp, link: &LinkTracker) -> Option<CookEvent> {
        if link.state(now) == LinkState::Docked {
            self.docked_at = self.docked_at.max(Some(now));
            return None;
        }
        if link.is_before_first_connection() {
            return None;
        }
        let seen_at = self.cook.as_ref()?.seen_at;
        if self.lost_since.is_some() {
            return None;
        }
        let since = link.last_heard().into_iter().chain(self.docked_at).fold(seen_at, Ord::max);
        if now.millis_since(since) <= PROBE_LOST_AFTER_MILLIS {
            return None;
        }
        self.lost_since = Some(since);
        Some(CookEvent::ProbeLost)
    }
}

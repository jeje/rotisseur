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
//!   the probe has gone unheard for more than [`PROBE_LOST_AFTER_MILLIS`], and is not docked.
//!   **Probe found**: it is heard again, so that the client withdraws its alert.
//! - **Cook ended**: a cook that started cooking turns idle or ended, with its [`CookSummary`].
//!
//! The rules read the snapshot and the link only, and name no driver. They run on the times the
//! client gives, never on a clock of their own. Those come from a monotonic clock (see
//! [`Timestamp`]).

#![no_std]

use rotisseur_link::{LinkState, LinkTracker};
use rotisseur_model::{ChannelKind, CookState, CookStatus, Snapshot, Timestamp};

/// How long the probe may go unheard during a cook before the probe-lost event, in milliseconds:
/// how long a person can be left unaware, the same for every probe.
pub const PROBE_LOST_AFTER_MILLIS: u64 = 60 * 1000;

/// A moment of a cook that calls for attention.
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum CookEvent {
    /// The cook reached its target.
    TargetReached,
    /// The probe has gone unheard for more than [`PROBE_LOST_AFTER_MILLIS`] during a cook under
    /// way, and is not docked.
    ProbeLost,
    /// The probe is heard again after a probe-lost event, whether the cook is still under way or
    /// not: the client withdraws its alert.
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
    /// When the first snapshot that reported it was given: the silence counts from then while the
    /// probe was never heard.
    seen_at: Timestamp,
    /// A state of cooking, target reached or resting was seen.
    started: bool,
    target_celsius: Option<f32>,
    time_to_target_seconds: Option<u32>,
    peak_core_celsius: Option<f32>,
}

impl Cook {
    const fn new(seen_at: Timestamp) -> Self {
        Self {
            seen_at,
            started: false,
            target_celsius: None,
            time_to_target_seconds: None,
            peak_core_celsius: None,
        }
    }

    /// Takes a snapshot that reports the cook in `status`, after one in `previous`.
    fn follow(&mut self, status: &CookStatus, snapshot: &Snapshot, previous: Option<CookState>) {
        match status.state {
            CookState::Cooking | CookState::TargetReached | CookState::Resting => {
                self.started = true;
            }
            _ => {}
        }
        if status.target_celsius.is_some() {
            self.target_celsius = status.target_celsius;
        }
        match status.state {
            // Taken back before its target: the time to target goes with the target reached next.
            CookState::TargetSet | CookState::Cooking => self.time_to_target_seconds = None,
            CookState::TargetReached if previous == Some(CookState::Cooking) => {
                self.time_to_target_seconds = status.elapsed_cooking_seconds;
            }
            _ => {}
        }
        if let (true, Some(core)) = (self.started, snapshot.channels.get(ChannelKind::Core)) {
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
    /// for a state that clears it.
    done: bool,
    /// The state of the last snapshot that reported a cook.
    last_state: Option<CookState>,
    /// While a probe-lost event is out, when the silence it reports began.
    lost_since: Option<Timestamp>,
}

impl CookEvents {
    /// No cook followed yet: started afresh, as after the app restarts, the tracker judges the
    /// cook from what it receives from then on, so that an alert lost with the app is raised
    /// again once.
    #[must_use]
    pub const fn new() -> Self {
        Self { cook: None, done: false, last_state: None, lost_since: None }
    }

    /// Takes the session's snapshot after a frame received at `now`, once `link` has been fed it,
    /// and returns the events it raised, in this order: probe found, target reached, cook ended,
    /// probe lost. A snapshot that reports no cook, such as one from a session just opened,
    /// changes nothing of the cook.
    pub fn on_snapshot(
        &mut self,
        snapshot: &Snapshot,
        now: Timestamp,
        link: &LinkTracker,
    ) -> impl Iterator<Item = CookEvent> + use<> {
        let found = self.probe_found(link);
        let (target_reached, ended) = match &snapshot.cook {
            Some(status) => self.follow(status, snapshot, now),
            None => (None, None),
        };
        let lost = self.probe_lost(now, link);
        [found, target_reached, ended, lost].into_iter().flatten()
    }

    /// Takes the time `now`, when no frame comes, and returns the events it raised: probe found,
    /// then probe lost.
    pub fn tick(
        &mut self,
        now: Timestamp,
        link: &LinkTracker,
    ) -> impl Iterator<Item = CookEvent> + use<> {
        let found = self.probe_found(link);
        let lost = self.probe_lost(now, link);
        [found, None, None, lost].into_iter().flatten()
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
        let previous = self.last_state.replace(state);
        let was_done = self.done;
        if let Some(done) = state.target_reached() {
            self.done = done;
        }
        let target_reached =
            (state == CookState::TargetReached && !was_done).then_some(CookEvent::TargetReached);
        let under_way = match state {
            CookState::TargetSet
            | CookState::Cooking
            | CookState::TargetReached
            | CookState::Resting => true,
            CookState::Idle | CookState::Ended => false,
            CookState::Unknown { .. } => self.cook.is_some(),
        };
        if under_way && self.cook.is_none() {
            self.cook = Some(Cook::new(now));
        }
        if let Some(cook) = &mut self.cook {
            cook.follow(status, snapshot, previous);
        }
        let ended = if under_way {
            None
        } else {
            // Done before this state: idle clears it.
            self.cook
                .take()
                .filter(|cook| cook.started)
                .map(|cook| CookEvent::CookEnded(cook.summary(was_done)))
        };
        (target_reached, ended)
    }

    /// The probe-found event, once `link` has heard the probe after the silence a probe-lost event
    /// reported.
    fn probe_found(&mut self, link: &LinkTracker) -> Option<CookEvent> {
        let since = self.lost_since?;
        let heard_since = link.last_heard().is_some_and(|heard| heard > since);
        heard_since.then(|| {
            self.lost_since = None;
            CookEvent::ProbeFound
        })
    }

    /// The probe-lost event, once the probe has gone unheard for more than
    /// [`PROBE_LOST_AFTER_MILLIS`] at `now` during the cook under way, and is not docked.
    fn probe_lost(&mut self, now: Timestamp, link: &LinkTracker) -> Option<CookEvent> {
        let seen_at = self.cook.as_ref()?.seen_at;
        if self.lost_since.is_some() {
            return None;
        }
        let since = link.last_heard().unwrap_or(seen_at);
        if now.millis_since(since) <= PROBE_LOST_AFTER_MILLIS
            || link.state(now) == LinkState::Docked
        {
            return None;
        }
        self.lost_since = Some(since);
        Some(CookEvent::ProbeLost)
    }
}

//! How a remaining-time estimate becomes what a person sees, the same on every client.
//!
//! Until an estimate lands within [`SETTLED_MILLIS`] of the countdown, the time is shown as
//! approximate: "about N min", in steps of 5 minutes. Then it counts down with the clock, and each
//! later estimate is reached smoothly: over [`SMOOTHING_MILLIS`] when it is below the display, at
//! half the clock's speed when it is above, and never going up, unless the display would run out
//! before meeting it. A larger correction makes the time approximate again.
//!
//! These rules and their thresholds come from the one recorded cook, followed by a single probe
//! (`docs/research/2026-12-16-fixture-review.md`). Its estimates came every 32 s and were
//! repeated every second. They were pessimistic at first and moved by minutes while they settled.
//! Another source of estimates may not behave this way: see stage 5 of `docs/ROADMAP.md`.
//!
//! The rules run on the timestamps they are given, never on a clock of their own. Those come from
//! a monotonic clock (see [`Timestamp`]): a wall clock that jumps would freeze or empty the
//! countdown.

use crate::model::{CookState, CookStatus, Timestamp};

/// Largest correction an estimate may bring for the time to be shown precisely.
pub const SETTLED_MILLIS: u64 = 2 * 60 * 1000;

/// Time over which the precise display reaches a new estimate.
pub const SMOOTHING_MILLIS: u64 = 30 * 1000;

/// Step of the approximate display, and its smallest value.
const APPROXIMATE_STEP_MILLIS: u64 = 5 * 60 * 1000;

/// What a client shows for the remaining time.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RemainingTime {
    /// No cook is under way: idle, target set, or a state the rules do not cover, before the
    /// target is reached.
    Inactive,
    /// Cooking, and the probe has no estimate yet.
    Estimating {
        /// Time since the cook entered the cooking state, in seconds.
        elapsed_cooking_seconds: Option<u32>,
    },
    /// "About N min" while estimates settle: N is a multiple of 5, never below 5.
    Approximate {
        /// Remaining minutes, rounded to the nearest 5.
        minutes: u32,
    },
    /// Minutes and seconds, counting down.
    Precise {
        /// Remaining seconds, rounded up.
        remaining_seconds: u32,
        /// Estimated end, on the monotonic clock: the current time plus the remaining time. A
        /// client shows it as a time of day by adding `ends_at.millis_since(now)` to its wall
        /// clock.
        ends_at: Timestamp,
    },
    /// The target is reached: the cook is done. It stays done through the states that follow,
    /// such as resting, until a new cook starts.
    Done,
}

impl RemainingTime {
    /// The estimated end, given during a precise display only.
    #[must_use]
    pub const fn ends_at(&self) -> Option<Timestamp> {
        match self {
            Self::Precise { ends_at, .. } => Some(*ends_at),
            _ => None,
        }
    }
}

/// The countdown of one estimate: `millis` remaining at `at`, then counting down with the clock.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
struct Countdown {
    at: Timestamp,
    millis: u64,
}

impl Countdown {
    const fn at(self, now: Timestamp) -> u64 {
        self.millis.saturating_sub(now.millis_since(self.at))
    }
}

/// How the precise display reaches a new estimate, from where it stood when the estimate came.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
struct Smoothing {
    /// The new estimate.
    estimate: Countdown,
    /// What the display showed when it came.
    from_millis: u64,
}

impl Smoothing {
    /// Reaching `estimate` from `from_millis`, the display when it came.
    const fn new(estimate: Countdown, from_millis: u64) -> Self {
        // Further above the display than the display itself, the estimate's countdown would only
        // be met after the display reached zero, while the probe still counts time: start over
        // from the estimate. This is the one way the precise display goes up.
        if estimate.millis.saturating_sub(from_millis) > from_millis {
            Self { estimate, from_millis: estimate.millis }
        } else {
            Self { estimate, from_millis }
        }
    }

    fn at(self, now: Timestamp) -> u64 {
        let elapsed = now.millis_since(self.estimate.at);
        let target = self.estimate.at(now);
        let from = self.from_millis;
        // Below the display, the estimate is reached within the smoothing time, faster than the
        // clock.
        if self.estimate.millis <= from {
            if elapsed >= SMOOTHING_MILLIS {
                return target;
            }
            // Straight to where the estimate's countdown stands at the end of the smoothing, even
            // below zero: an estimate under 30 s then keeps its pace, and the result stops at zero.
            let total_drop = from + SMOOTHING_MILLIS - self.estimate.millis;
            // `total_drop * elapsed / SMOOTHING_MILLIS`, split so that nothing overflows: `elapsed`
            // is below `SMOOTHING_MILLIS` here. No 128-bit division: the ESP32's runtime has none.
            let drop = total_drop / SMOOTHING_MILLIS * elapsed
                + total_drop % SMOOTHING_MILLIS * elapsed / SMOOTHING_MILLIS;
            from.saturating_sub(drop)
        } else {
            // Above it, a straight line could reach zero before the estimate's countdown, which
            // would stop it there while the probe still counts time: run at half the clock's speed
            // until the display meets that countdown, which `new` makes happen before zero.
            from.saturating_sub(elapsed / 2).min(target)
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Mode {
    Approximate(Countdown),
    Precise(Smoothing),
}

/// Follows one cook's estimates and says what to show.
#[derive(Debug, Clone, Default)]
pub struct CookProgress {
    status: Option<CookStatus>,
    /// The estimate last received, as the probe sent it.
    last_estimate: Option<u32>,
    mode: Option<Mode>,
    /// The cook reached its target: the states that follow still show it done.
    target_reached: bool,
}

impl CookProgress {
    /// No cook followed yet.
    #[must_use]
    pub const fn new() -> Self {
        Self { status: None, last_estimate: None, mode: None, target_reached: false }
    }

    /// Takes the latest cook status, received at `now`. Call it for every status a probe sends,
    /// across reconnections; a probe that has reported no cook yet, such as a session just
    /// opened, has nothing to pass. A remaining time that differs from the previous one is a new
    /// estimate: one recomputed to the same value cannot be told from a repeated status, and the
    /// display keeps counting down.
    pub fn update(&mut self, status: &CookStatus, now: Timestamp) {
        let previous = self.status.replace(*status);
        if let Some(target_reached) = status.state.target_reached() {
            self.target_reached = target_reached;
        }
        let estimate = match *status {
            CookStatus { state: CookState::Cooking, remaining_seconds: Some(estimate), .. } => {
                estimate
            }
            // Neither an estimate nor an elapsed time, as when a connection reopens and the probe
            // has not sent its own yet: the status says nothing of the cook's progress, and the
            // display stays as it was, elapsed time included.
            CookStatus {
                state: CookState::Cooking,
                remaining_seconds: None,
                elapsed_cooking_seconds: None,
                ..
            } => {
                if previous.is_some_and(|previous| previous.state == CookState::Cooking) {
                    self.status = previous;
                }
                return;
            }
            // A state no mapping knows: the countdown goes on until cooking resumes.
            CookStatus { state: CookState::Unknown { .. }, .. } => return,
            // Only a cooking state carries estimates; any other state starts over.
            _ => {
                self.last_estimate = None;
                self.mode = None;
                return;
            }
        };
        if self.last_estimate == Some(estimate) {
            return;
        }
        self.last_estimate = Some(estimate);
        let new = Countdown { at: now, millis: u64::from(estimate) * 1000 };
        self.mode = Some(match self.mode {
            None => Mode::Approximate(new),
            Some(Mode::Approximate(previous)) => {
                let countdown = previous.at(now);
                if countdown.abs_diff(new.millis) <= SETTLED_MILLIS {
                    // From the countdown under way, so that the switch does not jump up.
                    Mode::Precise(Smoothing::new(new, countdown))
                } else {
                    Mode::Approximate(new)
                }
            }
            Some(Mode::Precise(smoothing)) => {
                let shown = smoothing.at(now);
                if shown.abs_diff(new.millis) <= SETTLED_MILLIS {
                    Mode::Precise(Smoothing::new(new, shown))
                } else {
                    Mode::Approximate(new)
                }
            }
        });
    }

    /// What to show at `now`.
    #[must_use]
    pub fn remaining_time(&self, now: Timestamp) -> RemainingTime {
        let Some(status) = self.status else { return RemainingTime::Inactive };
        match status.state {
            CookState::TargetReached => RemainingTime::Done,
            CookState::Cooking => match self.mode {
                None => RemainingTime::Estimating {
                    elapsed_cooking_seconds: status.elapsed_cooking_seconds,
                },
                Some(Mode::Approximate(countdown)) => {
                    let steps =
                        (countdown.at(now) + APPROXIMATE_STEP_MILLIS / 2) / APPROXIMATE_STEP_MILLIS;
                    let minutes = u32::try_from(steps.max(1) * 5).unwrap_or(u32::MAX);
                    RemainingTime::Approximate { minutes }
                }
                Some(Mode::Precise(smoothing)) => {
                    // The end shown is the remaining time shown from now, so that the two agree.
                    let seconds = smoothing.at(now).div_ceil(1000);
                    RemainingTime::Precise {
                        remaining_seconds: u32::try_from(seconds).unwrap_or(u32::MAX),
                        ends_at: now.plus_millis(seconds * 1000),
                    }
                }
            },
            _ if self.target_reached => RemainingTime::Done,
            _ => RemainingTime::Inactive,
        }
    }
}

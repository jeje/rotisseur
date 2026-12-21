//! The `cook-progress` scenarios, on a test clock, and the replay of the recorded cook.

#![expect(
    clippy::indexing_slicing,
    clippy::panic,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use rotisseur_domain::cook_progress::{CookProgress, RemainingTime};
use rotisseur_domain::driver::{Driver, Session};
use rotisseur_domain::model::{CookState, CookStatus, Timestamp};
use rotisseur_testkit::{Event, at_seconds, recording};
use rotisseur_thermomix_sensor::{ThermomixSensor, characteristic};

const MIN: u32 = 60;

/// Time T of the scenarios, on the monotonic test clock: one hour after its origin. Any time
/// would do; this one leaves room for the estimates a scenario sends before T.
const T: Timestamp = Timestamp::from_millis(60 * 60 * 1000);

fn at(seconds_after_t: i64) -> Timestamp {
    let millis = i64::try_from(T.millis()).unwrap() + seconds_after_t * 1000;
    Timestamp::from_millis(u64::try_from(millis).unwrap())
}

fn cooking(remaining_seconds: Option<u32>) -> CookStatus {
    CookStatus {
        state: CookState::Cooking,
        target_celsius: Some(65.0),
        remaining_seconds,
        elapsed_cooking_seconds: Some(600),
    }
}

/// A cook whose estimates have settled: a precise display of `remaining` seconds at `T`.
fn precise_at_t(remaining: u32) -> CookProgress {
    let mut progress = CookProgress::new();
    progress.update(&cooking(Some(remaining + 64)), at(-64));
    progress.update(&cooking(Some(remaining + 32)), at(-32));
    assert_eq!(
        progress.remaining_time(T),
        RemainingTime::Precise { remaining_seconds: remaining, ends_at: at(i64::from(remaining)) }
    );
    progress
}

fn shown_seconds(remaining: RemainingTime) -> u32 {
    match remaining {
        RemainingTime::Precise { remaining_seconds, .. } => remaining_seconds,
        other => panic!("not precise: {other:?}"),
    }
}

// Countdown between estimates

#[test]
fn no_new_estimate_for_30_seconds() {
    let progress = precise_at_t(10 * MIN);
    assert_eq!(shown_seconds(progress.remaining_time(at(30))), 9 * MIN + 30);
}

#[test]
fn reconnection_mid_cook() {
    // A new connection reads the setup before the first status: cooking, with neither an
    // estimate nor an elapsed time.
    let mut progress = precise_at_t(10 * MIN);
    let reconnected = CookStatus { elapsed_cooking_seconds: None, ..cooking(None) };
    progress.update(&reconnected, at(5));
    assert_eq!(shown_seconds(progress.remaining_time(at(5))), 9 * MIN + 55);
    progress.update(&cooking(Some(9 * MIN + 50)), at(10));
    assert_eq!(shown_seconds(progress.remaining_time(at(10))), 9 * MIN + 50, "still precise");
}

#[test]
fn recorded_cook_with_a_reconnection() {
    // The link drops and reopens at 1000.458 s, while the display is precise.
    let samples = replay_recorded_cook(Some(1000.458));
    let switch =
        samples.iter().position(|(_, d)| matches!(d, RemainingTime::Precise { .. })).unwrap();
    assert!((739.0..740.0).contains(&samples[switch].0));
    let reconnection = samples.iter().any(|(t, _)| (1000.458..1000.459).contains(t));
    assert!(reconnection, "no display at the reconnection");
    for (t, remaining) in &samples[switch..] {
        assert!(matches!(remaining, RemainingTime::Precise { .. }), "t={t}: {remaining:?}");
    }
}

#[test]
fn estimate_unchanged() {
    // The probe recomputes its estimate every 32 to 58 s and repeats it every second in between:
    // a recomputation to the same value cannot be told from a repetition.
    let mut progress = precise_at_t(10 * MIN);
    for second in [0, 30, 60] {
        progress.update(&cooking(Some(10 * MIN + 32)), at(second));
    }
    assert_eq!(shown_seconds(progress.remaining_time(at(60))), 9 * MIN);
}

#[test]
fn unknown_state_mid_cook() {
    let mut progress = precise_at_t(10 * MIN);
    let unknown =
        CookStatus { state: CookState::Unknown { raw: 4 }, ..cooking(Some(10 * MIN + 32)) };
    progress.update(&unknown, at(5));
    assert_eq!(progress.remaining_time(at(5)), RemainingTime::Inactive);
    progress.update(&cooking(Some(10 * MIN + 32)), at(6));
    assert_eq!(shown_seconds(progress.remaining_time(at(6))), 9 * MIN + 54, "still precise");
}

#[test]
fn reconnection_before_the_first_estimate() {
    let mut progress = CookProgress::new();
    progress.update(&cooking(None), T);
    let reconnected = CookStatus { elapsed_cooking_seconds: None, ..cooking(None) };
    progress.update(&reconnected, at(5));
    assert_eq!(
        progress.remaining_time(at(5)),
        RemainingTime::Estimating { elapsed_cooking_seconds: Some(600) }
    );
}

#[test]
fn new_cook_without_an_estimate() {
    // An elapsed time without an estimate: a cook that has not estimated yet, not a reconnection.
    let mut progress = precise_at_t(10 * MIN);
    progress.update(&cooking(None), at(5));
    assert_eq!(
        progress.remaining_time(at(5)),
        RemainingTime::Estimating { elapsed_cooking_seconds: Some(600) }
    );
}

#[test]
fn partial_seconds_round_up() {
    // Every client shows the same second, and 0:00 only once the time is up.
    let progress = precise_at_t(10 * MIN);
    let half_second_later = T.plus_millis(500);
    assert_eq!(shown_seconds(progress.remaining_time(half_second_later)), 10 * MIN);
    assert_eq!(
        shown_seconds(progress.remaining_time(at(i64::from(10 * MIN) - 1).plus_millis(999))),
        1
    );
    assert_eq!(shown_seconds(progress.remaining_time(at(i64::from(10 * MIN)))), 0);
}

// Approximate while estimates settle

#[test]
fn first_estimate() {
    let mut progress = CookProgress::new();
    progress.update(&cooking(None), T);
    progress.update(&cooking(Some(44 * MIN + 31)), at(1));
    assert_eq!(progress.remaining_time(at(1)), RemainingTime::Approximate { minutes: 45 });
}

#[test]
fn approximate_never_below_5_minutes() {
    let mut progress = CookProgress::new();
    progress.update(&cooking(Some(2 * MIN)), T);
    assert_eq!(progress.remaining_time(T), RemainingTime::Approximate { minutes: 5 });
    assert_eq!(progress.remaining_time(at(600)), RemainingTime::Approximate { minutes: 5 });
}

/// Replays the status frames of the recorded cook on the test clock, as a client does: the cook
/// progress takes every cook status the session reports. From `reconnect_at`, a new session
/// takes over, which first reads the setup. Returns the display right after each new estimate
/// and after the reconnection, and fails if the precise display goes up.
fn replay_recorded_cook(mut reconnect_at: Option<f64>) -> Vec<(f64, RemainingTime)> {
    let mut session = ThermomixSensor.open_session();
    let mut progress = CookProgress::new();
    let mut setup = Vec::new();
    let mut previous = None;
    let mut samples = Vec::new();
    let mut shown: Option<u32> = None;
    for event in recording("thermomix-sensor", "2026-12-16-tm7-cook.jsonl") {
        let Event::Frame(frame) = event else { continue };
        if frame.characteristic == "EstimatorCookSetup" {
            setup.clone_from(&frame.value);
            continue;
        }
        if frame.characteristic != "EstimatorCookStatus" {
            continue;
        }
        let mut received = vec![(characteristic::ESTIMATOR_COOK_STATUS, &frame.value, frame.t)];
        if let Some(t) = reconnect_at.filter(|&t| frame.t >= t) {
            reconnect_at = None;
            session = ThermomixSensor.open_session();
            received.insert(0, (characteristic::ESTIMATOR_COOK_SETUP, &setup, t));
        }
        for (uuid, value, t) in received {
            session.on_frame(uuid, value, at_seconds(t)).unwrap();
            let Some(status) = session.snapshot().cook else { continue };
            progress.update(&status, at_seconds(t));
            let remaining = progress.remaining_time(at_seconds(t));
            if let RemainingTime::Precise { remaining_seconds, .. } = remaining {
                assert!(shown.is_none_or(|s| remaining_seconds <= s), "went up at t={t}");
                shown = Some(remaining_seconds);
            }
            if uuid == characteristic::ESTIMATOR_COOK_SETUP {
                samples.push((t, remaining));
            } else if status.state == CookState::Cooking && status.remaining_seconds != previous {
                if status.remaining_seconds.is_some() {
                    samples.push((t, remaining));
                }
                previous = status.remaining_seconds;
            }
        }
    }
    samples
}

#[test]
fn recorded_cook_settling() {
    let estimates = replay_recorded_cook(None);
    let (first_t, first) = estimates[0];
    assert_eq!(first_t, 547.215);
    assert_eq!(first, RemainingTime::Approximate { minutes: 45 });
    let switch =
        estimates.iter().position(|(_, d)| matches!(d, RemainingTime::Precise { .. })).unwrap();
    let switch_t = estimates[switch].0;
    assert!((739.0..740.0).contains(&switch_t), "precise from {switch_t}");
    for (t, remaining) in &estimates[..switch] {
        assert!(matches!(remaining, RemainingTime::Approximate { .. }), "t={t}: {remaining:?}");
    }
    for (t, remaining) in &estimates[switch..] {
        assert!(matches!(remaining, RemainingTime::Precise { .. }), "t={t}: {remaining:?}");
    }
}

#[test]
fn switch_to_precise_from_the_countdown() {
    let mut progress = CookProgress::new();
    progress.update(&cooking(Some(20 * MIN + 10)), at(-240));
    // The countdown stands at 16 min 10 s at T: 1 min 57 s below the estimate.
    progress.update(&cooking(Some(18 * MIN + 7)), T);
    let mut shown = shown_seconds(progress.remaining_time(T));
    assert_eq!(shown, 16 * MIN + 10);
    for second in 1..=600 {
        let now = shown_seconds(progress.remaining_time(at(second)));
        assert!(now <= shown, "at T+{second}s: {now} after {shown}");
        shown = now;
    }
}

#[test]
fn large_correction_during_a_precise_display() {
    let mut progress = precise_at_t(20 * MIN);
    progress.update(&cooking(Some(15 * MIN)), T);
    assert_eq!(progress.remaining_time(T), RemainingTime::Approximate { minutes: 15 });
}

// Smoothed small corrections

#[test]
fn estimate_lower_than_the_countdown() {
    let mut progress = precise_at_t(8 * MIN);
    progress.update(&cooking(Some(7 * MIN)), T);
    let mut shown = shown_seconds(progress.remaining_time(T));
    for second in 1..=30 {
        let now = shown_seconds(progress.remaining_time(at(second)));
        assert!(now < shown, "at T+{second}s: {now} after {shown}");
        shown = now;
    }
    assert_eq!(shown, 6 * MIN + 30);
    assert_eq!(shown_seconds(progress.remaining_time(at(90))), 5 * MIN + 30, "then with the clock");
}

#[test]
fn estimate_higher_than_the_countdown() {
    let mut progress = precise_at_t(5 * MIN);
    progress.update(&cooking(Some(5 * MIN + 30)), T);
    let mut shown = shown_seconds(progress.remaining_time(T));
    for second in 1..=60 {
        let now = shown_seconds(progress.remaining_time(at(second)));
        assert!(now <= shown, "at T+{second}s: {now} after {shown}");
        shown = now;
    }
    assert_eq!(shown_seconds(progress.remaining_time(at(30))), 4 * MIN + 45);
    assert_eq!(shown, 4 * MIN + 30);
    assert_eq!(shown_seconds(progress.remaining_time(at(90))), 4 * MIN, "then with the clock");
}

#[test]
fn never_slower_than_half_the_clock() {
    // 5:32 is the estimate `precise_at_t` sent last: sent again, it is no new estimate.
    for above in (0..=2 * MIN).filter(|&above| above != 32) {
        let mut progress = precise_at_t(5 * MIN);
        let estimate = 5 * MIN + above;
        progress.update(&cooking(Some(estimate)), T);
        let mut shown = shown_seconds(progress.remaining_time(T));
        // Half the clock's speed meets the estimate's countdown after twice the gap at most.
        for second in (2..=2 * i64::from(above)).step_by(2) {
            let now = shown_seconds(progress.remaining_time(at(second)));
            assert!(now < shown, "{above} s above, at T+{second}s: {now} after {shown}");
            shown = now;
        }
        let met = at(2 * i64::from(above).max(30));
        let countdown = u32::try_from(i64::from(estimate) - 2 * i64::from(above).max(30)).unwrap();
        assert_eq!(shown_seconds(progress.remaining_time(met)), countdown, "{above} s above");
    }
}

#[test]
fn estimate_under_30_seconds() {
    // The estimate matches the countdown: the display keeps the clock's pace down to zero.
    let mut progress = precise_at_t(52);
    progress.update(&cooking(Some(20)), at(32));
    assert_eq!(
        progress.remaining_time(at(42)),
        RemainingTime::Precise { remaining_seconds: 10, ends_at: at(52) }
    );
    assert_eq!(shown_seconds(progress.remaining_time(at(52))), 0);
}

#[test]
fn estimate_higher_near_the_end() {
    // A straight line to where the estimate stands at T + 30 s would reach zero at T + 13.6 s,
    // while the probe still counts 4.4 s.
    let mut progress = precise_at_t(10);
    progress.update(&cooking(Some(18)), T);
    let mut shown = shown_seconds(progress.remaining_time(T));
    for second in 1..18 {
        let now = shown_seconds(progress.remaining_time(at(second)));
        assert!(now <= shown && now > 0, "at T+{second}s: {now} after {shown}");
        shown = now;
    }
    assert_eq!(shown_seconds(progress.remaining_time(at(16))), 2);
    assert_eq!(shown_seconds(progress.remaining_time(at(18))), 0);
}

#[test]
fn estimate_more_than_twice_the_display() {
    // At half the clock's speed, 0:40 would reach zero at T + 80 s while the probe still counts
    // 20 s: the display starts over from the estimate.
    let mut progress = precise_at_t(40);
    progress.update(&cooking(Some(100)), T);
    assert_eq!(
        progress.remaining_time(T),
        RemainingTime::Precise { remaining_seconds: 100, ends_at: at(100) }
    );
    assert_eq!(shown_seconds(progress.remaining_time(at(80))), 20);
}

#[test]
fn countdown_at_zero_before_the_target() {
    let mut progress = precise_at_t(10);
    assert_eq!(shown_seconds(progress.remaining_time(at(20))), 0);
    progress.update(&cooking(Some(30)), at(20));
    assert_eq!(shown_seconds(progress.remaining_time(at(20))), 30);
    assert_eq!(shown_seconds(progress.remaining_time(at(40))), 10);
}

#[test]
fn estimate_much_higher_than_the_countdown() {
    // 90 s higher: reaching it within 30 s would mean going up.
    let mut progress = precise_at_t(5 * MIN);
    progress.update(&cooking(Some(6 * MIN + 30)), T);
    let mut shown = shown_seconds(progress.remaining_time(T));
    for second in 1..=180 {
        let now = shown_seconds(progress.remaining_time(at(second)));
        assert!(now <= shown, "at T+{second}s: {now} after {shown}");
        assert!(now < 5 * MIN || second < 2, "at T+{second}s the display still moves");
        shown = now;
    }
    // Half the clock's speed until it meets the estimate's countdown, at T + 180 s.
    assert_eq!(shown_seconds(progress.remaining_time(at(60))), 4 * MIN + 30);
    assert_eq!(shown, 3 * MIN + 30);
    assert_eq!(
        shown_seconds(progress.remaining_time(at(240))),
        2 * MIN + 30,
        "then with the clock"
    );
}

// Estimating

#[test]
fn cooking_before_the_first_estimate() {
    let mut progress = CookProgress::new();
    progress.update(&cooking(None), T);
    assert_eq!(
        progress.remaining_time(T),
        RemainingTime::Estimating { elapsed_cooking_seconds: Some(600) }
    );
}

// Estimated end time

#[test]
fn end_time() {
    let progress = precise_at_t(12 * MIN);
    assert_eq!(progress.remaining_time(T).ends_at(), Some(at(i64::from(12 * MIN))));
    // Between two seconds, the end is still the time shown from now: 12 min 00 s, rounded up.
    let now = T.plus_millis(500);
    assert_eq!(
        progress.remaining_time(now).ends_at(),
        Some(now.plus_millis(u64::from(12 * MIN) * 1000))
    );
}

#[test]
fn no_end_time_while_approximate() {
    let mut progress = CookProgress::new();
    progress.update(&cooking(Some(44 * MIN + 31)), T);
    let remaining = progress.remaining_time(T);
    assert_eq!(remaining, RemainingTime::Approximate { minutes: 45 });
    assert_eq!(remaining.ends_at(), None);
}

// Target reached

#[test]
fn target_reached_during_a_countdown() {
    let mut progress = precise_at_t(40);
    let reached =
        CookStatus { state: CookState::TargetReached, remaining_seconds: Some(0), ..cooking(None) };
    progress.update(&reached, T);
    assert_eq!(progress.remaining_time(T), RemainingTime::Done);
    assert_eq!(progress.remaining_time(at(120)), RemainingTime::Done);
}

#[test]
fn resting_after_the_target() {
    let mut progress = CookProgress::new();
    let with_state = |state| CookStatus { state, remaining_seconds: Some(0), ..cooking(None) };
    progress.update(&with_state(CookState::TargetReached), T);
    for state in [CookState::Resting, CookState::Unknown { raw: 7 }, CookState::Ended] {
        progress.update(&with_state(state), at(60));
        assert_eq!(progress.remaining_time(at(60)), RemainingTime::Done, "{state:?}");
    }
    progress.update(&with_state(CookState::Idle), at(120));
    assert_eq!(progress.remaining_time(at(120)), RemainingTime::Inactive);
}

#[test]
fn no_cook_under_way() {
    let mut progress = CookProgress::new();
    assert_eq!(progress.remaining_time(T), RemainingTime::Inactive);
    let idle = CookStatus { state: CookState::Idle, remaining_seconds: None, ..cooking(None) };
    progress.update(&idle, T);
    assert_eq!(progress.remaining_time(T), RemainingTime::Inactive);
}

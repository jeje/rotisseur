//! Frame problems from a sequence of what a driver made of its frames: one test per rule of the
//! `frame_problems` module.

use rotisseur_domain::driver::{FrameContent, FrameError};
use rotisseur_domain::frame_problems::{FrameHealth, FrameProblem, THRESHOLD};

const CUT: Result<(), FrameError> = Err(FrameError::WrongLength { expected: 31, actual: 20 });
const DAMAGED: Result<(), FrameError> = Err(FrameError::BadChecksum);
const WHOLE: Result<(), FrameError> = Ok(());
const STATUS: Option<FrameContent> = Some(FrameContent::CookStatus);
const TEMPERATURES: Option<FrameContent> = Some(FrameContent::Temperatures);

fn record(
    health: &mut FrameHealth,
    content: Option<FrameContent>,
    result: Result<(), FrameError>,
    times: u32,
) {
    for _ in 0..times {
        health.record(content, &result);
    }
}

fn text(health: &FrameHealth) -> Option<String> {
    health.problem().map(|problem| problem.to_string())
}

#[test]
fn three_rejections_in_a_row_make_a_problem_and_two_do_not() {
    let mut health = FrameHealth::new();
    record(&mut health, STATUS, CUT, THRESHOLD - 1);
    assert_eq!(health.problem(), None);
    record(&mut health, STATUS, CUT, 1);
    assert_eq!(
        health.problem(),
        Some(FrameProblem {
            content: FrameContent::CookStatus,
            error: FrameError::WrongLength { expected: 31, actual: 20 },
            rejected_in_a_row: 3,
        })
    );
}

#[test]
fn whole_frames_of_another_content_neither_count_nor_break_the_run() {
    let mut health = FrameHealth::new();
    for _ in 0..3 {
        record(&mut health, STATUS, CUT, 1);
        record(&mut health, TEMPERATURES, WHOLE, 1);
    }
    assert_eq!(text(&health).as_deref(), Some("F1 · status · 3"));
}

#[test]
fn a_whole_frame_of_the_same_content_clears_the_problem_and_the_count() {
    let mut health = FrameHealth::new();
    record(&mut health, STATUS, CUT, 5);
    record(&mut health, STATUS, WHOLE, 1);
    assert_eq!(health.problem(), None);
    record(&mut health, STATUS, CUT, 2);
    assert_eq!(health.problem(), None);
    record(&mut health, STATUS, CUT, 1);
    assert_eq!(text(&health).as_deref(), Some("F1 · status · 3"));
}

#[test]
fn a_frame_without_a_content_neither_counts_nor_clears() {
    let mut health = FrameHealth::new();
    record(&mut health, None, CUT, 5);
    assert_eq!(health.problem(), None);
    record(&mut health, STATUS, CUT, 3);
    record(&mut health, None, WHOLE, 1);
    assert_eq!(text(&health).as_deref(), Some("F1 · status · 3"));
}

#[test]
fn damaged_frames_read_f2() {
    let mut health = FrameHealth::new();
    record(&mut health, STATUS, DAMAGED, 4);
    assert_eq!(text(&health).as_deref(), Some("F2 · status · 4"));
}

#[test]
fn the_latest_rejection_names_the_code() {
    let mut health = FrameHealth::new();
    record(&mut health, STATUS, CUT, 2);
    record(&mut health, STATUS, DAMAGED, 1);
    assert_eq!(text(&health).as_deref(), Some("F2 · status · 3"));
}

#[test]
fn the_longest_run_is_the_problem() {
    let mut health = FrameHealth::new();
    record(&mut health, STATUS, CUT, 4);
    record(&mut health, TEMPERATURES, CUT, 3);
    assert_eq!(text(&health).as_deref(), Some("F1 · status · 4"));
}

#[test]
fn a_tie_goes_to_temperatures_then_status_then_setup_then_battery() {
    let mut health = FrameHealth::new();
    for content in FrameContent::ALL.into_iter().rev() {
        record(&mut health, Some(content), CUT, 3);
    }
    assert_eq!(text(&health).as_deref(), Some("F1 · temperatures · 3"));
    record(&mut health, TEMPERATURES, WHOLE, 1);
    assert_eq!(text(&health).as_deref(), Some("F1 · status · 3"));
    record(&mut health, STATUS, WHOLE, 1);
    assert_eq!(text(&health).as_deref(), Some("F1 · setup · 3"));
    record(&mut health, Some(FrameContent::CookSetup), WHOLE, 1);
    assert_eq!(text(&health).as_deref(), Some("F1 · battery · 3"));
}

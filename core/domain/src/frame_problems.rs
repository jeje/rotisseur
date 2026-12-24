//! Whether a driver keeps rejecting the frames of one content, and the short code a person passes
//! on to the developer when it does. The same on every client.
//!
//! One rejected frame can be noise; [`THRESHOLD`] rejected in a row, of one content, are a frame
//! problem. Each content counts apart ([`FrameContent`]): whole temperature frames between cut
//! status frames neither count nor break the status run. A frame of the same content that the
//! driver accepts clears it. A frame the driver does not decode has no content, and does
//! neither. A new connection clears nothing: reconnecting is no proof that frames now arrive
//! whole.
//!
//! The code reads `F1 · status · 122`: the latest rejection's code ([`FrameError::code`]), the
//! content's name and the count, the same in every language, with no address or serial.

use core::fmt;

use crate::driver::{FrameContent, FrameError};

/// How many frames of one content must be rejected in a row to make a frame problem.
pub const THRESHOLD: u32 = 3;

/// A content whose frames the driver keeps rejecting.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct FrameProblem {
    /// What the rejected frames carry.
    pub content: FrameContent,
    /// Why the latest of them was rejected: it names the code.
    pub error: FrameError,
    /// How many frames of this content were rejected in a row, [`THRESHOLD`] or more.
    pub rejected_in_a_row: u32,
}

impl FrameProblem {
    /// The short code: `F1` or `F2`, from the latest rejection.
    #[must_use]
    pub const fn code(&self) -> &'static str {
        self.error.code()
    }
}

/// `F1 · status · 122`.
impl fmt::Display for FrameProblem {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "{} · {} · {}", self.code(), self.content.name(), self.rejected_in_a_row)
    }
}

/// The frames of one content rejected in a row, and why the latest was.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
struct Run {
    rejected_in_a_row: u32,
    latest: Option<FrameError>,
}

/// The runs of rejected frames of a connection and the ones before it, one per content.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub struct FrameHealth {
    runs: [Run; FrameContent::ALL.len()],
}

impl FrameHealth {
    /// No frame rejected yet.
    #[must_use]
    pub fn new() -> Self {
        Self::default()
    }

    /// Records what the driver made of a frame of `content`: a rejection lengthens its run, an
    /// accepted frame clears it. A frame without a content changes nothing.
    pub fn record(&mut self, content: Option<FrameContent>, result: &Result<(), FrameError>) {
        let Some(run) = content.and_then(|content| self.runs.get_mut(content as usize)) else {
            return;
        };
        *run = match result {
            Ok(()) => Run::default(),
            Err(error) => Run {
                rejected_in_a_row: run.rejected_in_a_row.saturating_add(1),
                latest: Some(*error),
            },
        };
    }

    /// The frame problem: the longest run of [`THRESHOLD`] rejections or more, ties going to the
    /// first content of [`FrameContent::ALL`]; `None` while no run is that long.
    #[must_use]
    pub fn problem(&self) -> Option<FrameProblem> {
        let mut found: Option<FrameProblem> = None;
        for (content, run) in FrameContent::ALL.into_iter().zip(self.runs) {
            let Some(error) = run.latest else { continue };
            let longer = found.is_none_or(|found| run.rejected_in_a_row > found.rejected_in_a_row);
            if run.rejected_in_a_row >= THRESHOLD && longer {
                found =
                    Some(FrameProblem { content, error, rejected_in_a_row: run.rejected_in_a_row });
            }
        }
        found
    }
}

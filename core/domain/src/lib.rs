//! Everything below the drivers, the same on every client: the brand-free model of a probe, the
//! contract every driver fulfils, whether a probe is heard, whether its frames keep being rejected,
//! whether a signal was measured, how a remaining time is shown and when a cook calls for
//! attention.
//!
//! This crate depends on no other crate of the workspace, so it names no driver: each driver
//! depends on it, and `rotisseur-core` brings them together. It runs without the standard library
//! and without a heap, so the ESPHome gateway uses it unchanged.

#![no_std]

pub mod cook_events;
pub mod cook_progress;
pub mod driver;
pub mod frame_problems;
pub mod link;
pub mod model;
pub mod signal;

# Design

## Context

`add-android-direct-mode` saves probes in DataStore with their last-seen time on the wall clock,
and the core infers a saved probe's presence from it (`probe-listing` › Presence): nearby within
30 s, away since the last-seen time otherwise. The 30 s hold while the scan runs at full rate.
The measurements behind them are in `docs/research/2026-12-21-scan-signal.md`.

## Goals / Non-Goals

**Goals:**

- A probe in reach reads "Nearby" for as long as the list shows, without blinking.
- One rule for the first screen at start.

**Non-Goals:**

- States that need a connection (cooking, lost, docked): they come with
  `add-android-background-following`, from the link state.

## Decisions

- **List scan restarted.** Android slows a scan down once it has lasted longer than its scan
  timeout: 10 minutes in AOSP, 5 on the phone measured. Behind a wall, a charger then went
  75.6 s without being heard. The list's scan stops and starts again every 4 minutes, through
  `ScanStarts`, so that the nearby window stays at 30 s; the longest gap at full rate behind a
  wall was 13.1 s. A wider window would only hide part of the slowdown. The wizard's scan (A3),
  bounded to 30 s, needs no restart.
- **Presence redrawn on the clock.** The list asks the core for each row's presence when a
  last-seen time changes and once a second, so that "Nearby" gives way to "Last seen" 30 s
  after the last advertisement even when nothing is heard.
- **First screen at start.** With no saved probe at start, the app shows the wizard
  (`probe-pairing` › First-run wizard), whether or not a probe was saved before: one rule, and no
  flag to keep. Forgetting the last probe while the app runs shows the empty list (B1), not the
  wizard. `docs/UX.md`'s flow map, which sends every later launch to B, follows.
- **Licences in Settings.** The licences the theme module ships (Sora, Lucide) and the Rust
  crates' licence texts, once `add-android-release` brings them, show from Settings.

## Risks / Trade-offs

- [A probe in reach still blinks to "Last seen" on some phones, if their scan timeout is shorter
  than 4 minutes] → the restart period is a constant in `:pairing`, measured again on the next
  phone.
- [A scan restarted every 4 minutes counts against Android's five starts in 30 s] → the restart
  goes through `ScanStarts`, which makes a start wait its turn.

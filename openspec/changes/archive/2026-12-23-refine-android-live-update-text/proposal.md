# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. The Live Update card of `enrich-android-live-update`
lines up four lines without hierarchy and stands more than twice as tall as other cards. Its
countdown, drawn by Android next to the title, reads as a time of day; the remaining time shows
twice, once as that countdown and once as the end time; "44 °C / 65 °C" reads as a fraction; the
probe's name takes the second line even when only one cook runs; and the details line, ambient and
elapsed time, is already full. This change is step A of a two-step rework: the card's text only.

## What Changes

- The title reads the core on its way to the target, "44 °C → 65 °C", instead of
  "44 °C / 65 °C".
- With a precise estimate the text is one line, the time left and the end time: "14 min left ·
  ready around 15:38", the end time the clock plus the minutes shown, so the two never disagree,
  posted again as either changes; `docs/UX.md` gives the French. The
  approximate estimate reads "About 15 min left".
- **BREAKING** (behaviour): no chronometer any more. The notification no longer shows Android's
  countdown in its header or its chip, and no time at all in its header; the chip shows the
  minutes left, "14 min", from the app's own text.
- The Live Update drops its details line: the ambient and the elapsed time stay on the cook
  screen. The classic notification keeps them when expanded.
- The probe's name shows in the header only while several cooks are followed.
- "Stop following" stays on the card.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `cook-notification`: the title reads core → target, the text is one line with the time left and
  the end time, refreshed each minute instead of a chronometer, the Live Update has no details
  line, and the probe's name shows only when several cooks are followed.

## Out of scope

- Step B: the bar's colour (`Segment.setColor`) and the target's mark (an end icon instead of the
  green point). Tried on a phone outside this change; the bar, its tracker and its point stay as
  they are.
- `MetricStyle`, which needs Android 17.
- The alerts (E6, E7) and the cook ended summary (E8): their text and their probe's name stay as
  they are.
- The cook screen: unchanged.
- A vendor skin's own rendering of the Live Update (lock-screen activity bar, chip): Android's
  choice, accepted as is.

## Impact

- `android/monitoring`: the countdown line carries the minutes left; when the notification is
  posted again; the chip's text during a countdown. Built and tested on the JDK.
- `android/ui`: the title and text strings, English and French, and the notification preview with
  its screenshot references.
- `android/app`: no chronometer, no details on the Live Update, the probe's name only with several
  cooks, and every ongoing notification posted again when the count of cooks crosses one.
- `docs/UX.md`: the ongoing notification's parts, states and chip.

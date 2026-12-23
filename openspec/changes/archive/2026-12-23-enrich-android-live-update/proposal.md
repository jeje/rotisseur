# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. The Live Update of `add-android-cook-notifications`
shows the cook as a plain bar: nothing marks where the core is, nor where the target is, and the
notification carries none of the app's colour (D-112, from the Material 3 Expressive study). And
when the person has turned live notifications off for the app, Android shows the Live Update's
content as an ordinary notification, which drops the expanded details: the ambient and the elapsed
time are lost.

## What Changes

- The Live Update's progress bar marks the core with a tracker icon, Lucide's thermometer on an
  aubergine disc, and the target with a point near the end of the bar.
- The notification takes the app's accent, aubergine, as its colour, without colorizing it, which
  would keep Android from promoting it.
- Before each post the app asks Android whether it may promote the app's notifications; when it
  may not, the notification takes the classic form it has before Android 16, its details shown
  when expanded.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `cook-notification`: the Live Update marks the core and the target, takes the app's accent, and
  is posted in the classic form whenever Android may not promote it.

## Out of scope

- Coloured segments for the rise and the last degrees before the target: the core has no "almost
  ready" threshold, and deciding one in the app would duplicate a cook rule outside the core. Left
  as an open question.
- The Material 3 Expressive migration, the wavy ring, the type scale and the Settings screen.
- The semantic styles of segments and points (`setSemanticStyle`), which need Android 17.
- What the notification says, the chip, the countdown and the alerts: unchanged.

## Impact

- `android/app`: the Live Update's `ProgressStyle`, its accent colour, a tracker drawable drawn
  from Lucide's thermometer (`NOTICE` names it), and the promotion check.
- `android/monitoring`: where the target's point sits on the bar, built and tested on the JDK.
- `docs/UX.md`: the colours of the Live Update, which the app no longer leaves wholly to Android.

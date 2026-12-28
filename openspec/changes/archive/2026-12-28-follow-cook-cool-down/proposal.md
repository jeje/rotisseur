# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode. On the first real cook followed on a phone, the TM7
switched itself off a while after the cook, and with it any way to watch the dish cool down. In the
maintainer's words: "It will switch itself off after a while, so there is no way to watch it cool
down. We should make this possible from the app, even if it is optional." The app could take that
role, but it lets go too early: it closes its link 30 minutes after the cook's summary shows
(`cook-monitoring` › The summary ends monitoring), and the charger's advertisement carries no
measurement once the link is closed (`docs/PROTOCOL.md` § 2). Its screen goes on showing the core
during those 30 minutes, but its notification E8 shows only the summary, and the cook screen's chip
says "Cook ended" as if nothing were left to watch.

On that same cook, E8 never reached the paired watch: it took the place of the ongoing notification,
which cannot be swiped away, and the watch's companion app skips such notifications.

The maintainer chose to follow the cool-down by default, with no setting: the ongoing notification
shows the core while the dish cools, silently, and the app lets go 2 hours after the cook ended. E8,
the summary, is posted apart from it, can be swiped away, and vibrates once, so a watch shows it.

## What Changes

- **The cool-down.** Once the core reports the cook ended, the app keeps its link and follows the
  core for 2 hours after the cook's end, instead of 30 minutes after its summary shows. The 2 hours
  are one constant, counted from the cook's end, with no rule on the core temperature. "Done", the
  probe back in its charger and "Stop following" still end it at any time, and a new cook on the
  same probe ends it as today.
- **The ongoing notification follows the core.** While the cool-down lasts and the probe is heard,
  the ongoing notification shows the core next to the peak, "76 °C, peak 96 °C" ("76 °C, max
  96 °C" in French), under the title "Cooling" (« Refroidit »), the word of the C7 chip, while E8
  keeps "Cook ended". Its expanded view keeps the outcome, such as
  "65 °C reached in 27 min". It stays silent, on its low-importance channel, and is no Live
  Update. While the probe is unheard it shows the summary of today rather than a stale core.
- **E8 apart, once.** On the cook's end, the summary of today is posted as a notification of its
  own, which can be swiped away, on a new channel "Cook ended" that vibrates without a sound and
  without a heads-up. It vibrates once: updated when the cool-down ends, it stays quiet, and swiped
  away, it does not come back. A watch paired with the phone shows it, and swiping it on one side
  takes it from the other. A touch opens the cook screen during the cool-down, the app after.
- **E8 stays.** When the cool-down ends, the ongoing notification goes and E8 stays, unchanged: the
  summary of today, dismissible.
- **The C7 chip.** During the cool-down, the cook screen's chip, and the probe's row in the list,
  read "Cooling" ("Refroidit" in French) instead of "Cook ended", in the normal tone while the probe
  is heard. The screen's readout already shows the core: it does not change.
- **No probe-lost alert during the cool-down.** The core raises its probe-lost event only during a
  cook, so E7 cannot ring once the cook ended. The change states it in the spec and tests it.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `cook-monitoring`: the summary no longer ends monitoring after 30 minutes; the cool-down ends it,
  2 hours after the cook ended.
- `cook-alerts`: the cook-ended summary is posted apart from the ongoing notification, vibrates
  once and can be swiped away; the ongoing notification shows the core while the cool-down lasts;
  the probe-lost alert never rings once the cook ended.
- `cook-notification`: the cool-down's ongoing notification names its probe, as the summary does.
- `cook-screen`: the chip reads "Cooling" during the cool-down.

## Out of scope

- A setting, a button or an option to turn the cool-down off or on: the maintainer chose none.
- The ongoing notification on a watch: the cool-down's live core stays on the phone, as a cook's
  Live Update does today.
- A rule that ends the cool-down on the core's temperature, such as a threshold or a stable core.
- The ESPHome gateway and the macOS app: their own stages.
- What the charger sends once the TM7 switches off (`docs/PROTOCOL.md` § 6, question 12): a field
  check listed in the roadmap's Pending checks, not a task of this change.
- A real cook. The cool-down followed on a phone after a real cook, and E8 on a watch, are listed in
  the roadmap's Pending checks, not tasks of this change.

## Impact

- `android/monitoring`: `CookMonitor` ends the cool-down 2 hours after the cook ended,
  `COOL_DOWN_MILLIS` in place of `SUMMARY_MILLIS`, and `Ending.COOL_DOWN_OVER` in place of
  `SUMMARY_TIMED_OUT`; `CookNotification.Ended` carries the core while the probe is heard.
- `android/ui`: the cool-down's text with the core, the chip's new string and the new channel's
  name, in English and French; the reference images of C7, C7 unheard and the cool-down's
  notification.
- `android/app`: `CookNotifications` creates the channel `cook_ended` and posts E8 on it;
  `MonitorService` posts E8 apart once the cook ended, without the core, and leaves it when
  monitoring ends.
- `docs/UX.md` (C7, E8, the channels, the watch, the flow map and the strings),
  `docs/ROADMAP.md` (stage 3, the Pending checks, and the "Later — Following the cool-down"
  section, which this change takes up), `docs/research/2026-12-27-brioche-cook.md` (its open
  question on the watch), `docs/PROTOCOL.md` § 1, `CONTEXT.md` (cool-down) and `README.md`'s
  status table.

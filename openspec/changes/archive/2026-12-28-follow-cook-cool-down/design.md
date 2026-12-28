# Design

## Context

See proposal.md for the motivation. The app's `CookMonitor`, in `android/monitoring`, wraps the
core's monitor for one probe. On the core's cook-ended event it keeps the event's summary and the
time it came, and its `tick` ends the monitoring once that summary is 30 minutes old
(`SUMMARY_MILLIS`, `Ending.SUMMARY_TIMED_OUT`). While a summary is kept, the rule "nothing to
monitor" stays quiet, and a new cook on the same probe drops the summary.

During those 30 minutes the link stays open and the core keeps decoding the probe's temperatures:
the cook screen's readout shows the core, but its chip says "Cook ended", and the ongoing
notification turns into the summary, `CookNotification.Ended`, with only its figures: target, time
to target and peak core. When the monitoring ends docked or timed out, `MonitorService` posts that
same summary again as a notification of its own that outlives the service (E8), on the silent
channel of the ongoing notification.

On the first real cook followed on a phone (`docs/research/2026-12-27-brioche-cook.md`), E8 never
reached the paired watch while monitoring went on: the ongoing notification cannot be swiped away,
and the watch's companion app filters such notifications out. The E8 posted on its own when
monitoring ended was silent and low-importance, and did not show on the watch either.

The core raises its probe-lost event only while a cook is under way (`cook-events`), and clears a
pending loss on the cook's end, so no probe-lost alert (E7) can ring once the cook ended.

## Goals / Non-Goals

**Goals:**

- The cool-down followed by default, ended by one constant: 2 hours after the cook ended.
- The ongoing notification shows the live core during the cool-down, silently.
- E8, the summary of today, posted apart from it at the cook's end, swipeable, vibrating once, so a
  watch shows it.
- The C7 chip says the dish is cooling.
- Logic stays in `android/monitoring`, tested on a JDK with a deterministic clock.

**Non-Goals:**

- A setting or a button.
- The cool-down's live core on a watch: it stays on the phone, as a cook's Live Update does.
- A rule on the core's temperature.
- A change to the core: its events already behave as the cool-down needs.

## Decisions

### One constant, counted from the cook's end

`SUMMARY_MILLIS` becomes `COOL_DOWN_MILLIS`, 2 hours, and `Ending.SUMMARY_TIMED_OUT` becomes
`Ending.COOL_DOWN_OVER`. The summary arrives with the cook-ended event, so its time is the cook's
end: the field that holds it is renamed to say so. `MonitorService` keeps the summary for
`COOL_DOWN_OVER` as it did for the timeout, and counts it as an ending away from the charger, so
the probe does not start on its own again until it was docked. `Ending` is never stored by its
name, so the rename moves nothing on the phone.

Rejected: ending the cool-down on the core, such as below 40 °C or once it stops falling. The
maintainer chose a ceiling alone; a threshold would need a value per dish, and a stable core can
mean a dish kept warm.

Rejected: a cool-down counted from the time the probe was last heard. A probe left out of its
charger and out of range would then hold the link longer; the 2 hours from the cook's end bound it.

### The live core rides on the ongoing notification

`CookNotification.Ended` gains `coreCelsius`, the core rounded to the degree. `MonitorState`
fills it only while the link is heard; unheard, lost or busy, it stays empty and the notification
shows the summary of today rather than a core that may be minutes old. The ongoing notification
keeps showing the ended stage for the whole cool-down, reposted whenever its content changes, which
here means once per degree, on the silent, low-importance channel it already uses: no sound, no
vibration, no Live Update. It names its probe, as the summary does, whether one cook or several are
followed: a finished cook is told apart from a cook under way by its probe.

The text is titled "Cooling" (« Refroidit »), the word of the C7 chip, and reads the core then the
peak, "76 °C, peak 96 °C", from a new string `ended_cooling`; without a peak, the core alone. While
the probe is unheard it keeps that title over the summary of today. The maintainer chose the title
on 2026-12-28, over "Cook ended": E8 keeps "Cook ended", so the two notifications of a finished cook
no longer share one title. The expanded view adds the outcome line
of today, "65 °C reached in 27 min", so the time to target stays one touch away. The English word
"peak" and the French « max » follow the maintainer's wording; the summary of today keeps its own
« cœur max ».

Rejected: a Live Update for the cool-down. It would promote a finished cook to the status bar and
the lock screen for 2 hours.

Rejected: leaving the last core while the probe is unheard, as the ongoing notification does during
a cook. During a cook the link banner and E7 tell the loss; during the cool-down nothing does, so a
stale core would read as a live one.

### E8 apart, on a channel of its own

On the tick where the core's cook-ended event arrives, `MonitorService` posts E8 as a notification
of its own, tagged with the probe's address like the alerts, with the summary of today and no core.
It can be swiped away, so the watch's companion app relays it, and swiping it on either side takes
it from the other. It is built with `setOnlyAlertOnce`: it vibrates when first posted, and stays
quiet when monitoring ends and it is posted again with a touch that opens the app rather than the
cook screen. The service remembers which probes it summarised: E8 swiped away during the cool-down
is not posted again, neither by a later tick nor when monitoring ends. A new cook on the same probe
withdraws it; "Done", "Stop following" and the service's end withdraw it too, as they do today.

The channel is a new one, `cook_ended`, "Cook ended" and « Fin de cuisson », of default importance,
with a vibration and no sound:

- Not `cook_in_progress`: it is of low importance and silent, so nothing would vibrate, and the
  watch received the earlier, silent E8 without showing it.
- Not `cook_alerts`: it is of high importance, with a sound and a heads-up, meant for what needs an
  action now, the target reached or the probe lost. A finished cook needs none: the dish is out.
- A channel of its own lets the person mute or silence E8 in Android's settings without touching
  the alerts, which keep their sound.
- Default importance shows E8 in the shade, on the lock screen and on the watch, without a heads-up
  over what the person is doing.

`createChannels` creates it beside the others; the first version's channel still goes.

Rejected: E8 kept as the ongoing notification's content, as before. The watch's companion app
skips notifications that cannot be swiped away, so the watch never shows the end of the cook.

Rejected: one vibration on the ongoing notification instead. An update of the ongoing notification
that alerts would vibrate on every repost unless `setOnlyAlertOnce`, and it would still not reach
the watch.

### The chip says "Cooling"

`chipText` gives a new string `chip_cooling`, "Cooling" and « Refroidit », for the ended stage: the
cook screen's chip and the probe's row in the list both use it. Its tone is normal while the probe
is heard, as for a cook under way, and dimmed while unheard, as for every stage. The notification's
title keeps `chip_cook_ended`, and so does the component sheet that shows the chip as an example.

Rejected: "Cook ended · cooling" in the chip. It is longer than the other chips, and the screen's
"Put the probe back in its charger" already says the cook is over.

### No probe-lost alert, by the core

The core already stays quiet: its probe-lost event is limited to a cook under way. The change adds a
JDK test that plays a cook to its end, then a silence longer than the minute after which the core
would declare the probe lost, and checks that no probe-lost alert comes and that the summary stays.
The `cook-alerts` spec states the behaviour.

## Risks / Trade-offs

- [The link held 2 hours instead of 30 minutes] → a second client of the charger, such as the TM7
  itself or another phone, waits longer for its slot. "Done", "Stop following" and docking still end
  it at once, and the charger takes two clients.
- [A probe unheard for the whole cool-down] → the monitoring holds 2 hours with nothing to show,
  as the summary keeps the rule "nothing to monitor" quiet. The bound is the same 2 hours; ending
  earlier is left to a later change if a real cook shows it matters.
- [The TM7 switching off may close the link] → what the charger does then is open
  (`docs/PROTOCOL.md` § 6, question 12). If it closes the link, the app reconnects as it does after
  any loss, and the cool-down shows the summary while unheard. The roadmap's Pending checks carry
  the field check.
- [A notification reposted once per degree] → about once a minute while the core falls; the channel
  is silent and the ongoing notification alerts once.
- [Two notifications for one finished cook during the cool-down] → the ongoing one with the core,
  titled "Cooling", and E8 with the summary, titled "Cook ended". E8 is the one a watch shows and
  the one that stays; the ongoing one goes when the cool-down ends.
- [A service restarted during the cool-down] → its monitoring starts again, and the core's
  cook-ended event posts E8 again, with its vibration, even if it was swiped away before. Rare;
  left as it is.
- [The watch out of range at the cook's end] → it may miss E8's vibration. The roadmap's Pending
  checks carry the watch's checks on a real cook.

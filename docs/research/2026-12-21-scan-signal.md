# 2026-12-21 — Scan signal strength and gaps, by place

This log checks the two values of `probe-listing` that the design of `add-android-direct-mode`
([`design.md`](../../openspec/changes/archive/2026-12-21-add-android-direct-mode/design.md))
held as hypotheses: the scan signal thresholds of A3 in [`../UX.md`](../UX.md) (good from
-70 dBm, fair from -85 dBm), and the 30 s within which B shows a saved probe as nearby. On the
way, it found that the phone slows down a scan that lasts longer than 5 minutes, which decides
the second value.

## Method

Read-only, with no cook running and no Thermomix connected:

- One phone, Android 17, screen on, the app in the foreground on A3, its pairing scan: one filter
  per discovery rule of the Thermomix Sensor driver, `SCAN_MODE_LOW_LATENCY`, every match
  reported. A temporary log line, never committed, printed the time and the signal strength of
  each scan result; the scan's 30 s bound was lifted for the session.
- The charger on a table, 0.5 m from the phone, then 3 m, then in the next room, behind one wall,
  about 7 m away. In the first round the probe stayed near the phone, out of its charger, so the
  charger had lost it from 3 m on; in the second round it lay beside the charger, out of it.
- Each place's span runs between two moves, the moves left out. Two logcat captures and two
  dumps were merged, a result kept once by its timestamp.
- The phone's Bluetooth state dump gave the app's scans: their start, their end, and whether the
  system timed them out.

The raw captures stay outside the repository; no address, identifier or unit-specific byte is
reproduced here.

## Findings

### The phone slows a scan down after 5 minutes

The phone's Bluetooth state dump sets `ScanTimeoutMillis` to 300000, 5 minutes. The app's first
scan ran 29 minutes and was marked as timed out. Five minutes after it started, the results it
received from the charger at 3 m fell from 1.15 to 0.16 per second. A new scan got the full rate
back, and lost it again 5 minutes after its own start.

The Bluetooth module of AOSP explains it
([`AdapterService.java`](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/main/android/app/src/com/android/bluetooth/btservice/AdapterService.java),
[`ScanManager.java`](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/main/android/app/src/com/android/bluetooth/le_scan/ScanManager.java),
branch `main`):

- The timeout comes from the device configuration key `scan_timeout_millis`, 10 minutes by
  default; this phone sets 5.
- It counts from the start of the scan. When it expires, `regularScanTimeout` moves a scan with
  filters to `SCAN_MODE_LOW_POWER`, and a scan without filters to opportunistic. Stopping and
  starting the scan again arms a new timeout.
- Only opportunistic scans and first-match scans are exempt.

### Signal strength and gaps, by place

The charger advertised steadily: about 1.5 results per second reached the phone at 0.5 m. "Full
rate" is the first 5 minutes of a scan, "slowed" what follows. Signal strengths are in dBm. The
longest gap counts the span's edges, as if a result had come at its start and the question were
asked at its end.

| Place | Scan | Span | Results per second | Median | p10 / p90 | Min / max | Good / fair / weak | Longest gap |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 0.5 m | full rate | 175 s | 1.54 | -52 | -60 / -47 | -76 / -44 | 269 / 1 / 0 | 2.6 s |
| 3 m | full rate | 88 s | 1.15 | -60 | -64 / -56 | -78 / -56 | 100 / 1 / 0 | 3.0 s |
| 3 m, probe beside | full rate | 225 s | 1.01 | -63 | -69 / -58 | -76 / -54 | 213 / 15 / 0 | 6.7 s |
| Behind a wall, probe beside | full rate | 297 s | 0.43 | -73 | -78 / -71 | -81 / -68 | 9 / 120 / 0 | 13.1 s |
| 3 m | slowed | 950 s | 0.16 | -64 | -72 / -56 | -79 / -54 | 127 / 25 / 0 | 24.1 s |
| Behind a wall | slowed | 459 s | 0.07 | -74.5 | -79 / -72 | -81 / -70 | 1 / 33 / 0 | 37.6 s |
| Behind a wall, probe beside | slowed | 360 s | 0.05 | -75 | -79 / -71 | -84 / -71 | 0 / 19 / 0 | 75.6 s |

- Whether the charger holds its probe or has lost it changes neither its signal nor its rate:
  at 3 m, 1.15 and 1.01 results per second, medians -60 and -63 dBm.
- No result was weak. The weakest, -84 dBm, came through the wall.

### A nearby window, replayed

Each span was replayed as if B showed the probe nearby for a window after each result, and away
once the window ran out with no new result:

| Place | Scan | 30 s window | 60 s window | 90 s window |
| --- | --- | --- | --- | --- |
| Every place | full rate | never away | never away | never away |
| 3 m | slowed | never away | never away | never away |
| Behind a wall | slowed | away 4 times, 4 % of the time | never away | never away |
| Behind a wall, probe beside | slowed | away 4 times, 25 % of the time | away once, 4 % of the time | never away |

Behind a wall with the probe beside, a slowed scan received a result every 19 s on average, and
the gaps spread like those of independent arrivals: the longest of 20 was 75.6 s, where
independent arrivals at that rate give about 68 s. Under that estimate, a gap over 60 s comes
about 8 times an hour, over 90 s about twice, over 120 s about once every 3 hours: no window
keeps a slowed scan behind a wall from blinking.

## Consequences

- **The thresholds split the places where a person expects them.** 0.5 m and 3 m read good,
  medians -52 to -63 dBm; behind a wall reads fair, medians -73 to -75 dBm. A3 shows the
  latest result, so a probe 3 m away may turn fair now and then: 7 % of the results with the
  probe beside, at full rate.
- **Weak stays unmeasured**: one wall was not enough to reach -85 dBm; the weakest result was
  -84 dBm.
- **30 s holds while a scan runs at full rate**, the longest gap being 13.1 s behind a wall. A
  scan slowed after 5 minutes on this phone, 10 by AOSP's default, leaves gaps up to 75.6 s
  behind a wall: a 30 s window then shows a probe in reach as away, a quarter of the time.
- **A wider window only hides the slowdown in part**, and keeps a probe that left shown as nearby
  for as long. A scan that B keeps at full rate, stopped and started again before the timeout,
  keeps the gaps measured at full rate.
- The gateway's Bluetooth proxies scan passively, at their own duty cycle: their gaps are not
  measured here.

## Decision

The maintainer kept both values, on 2026-12-21:

- The thresholds stay at -70 and -85 dBm. Weak stays unmeasured: no reading through two walls.
- The window stays at 30 s. B's scan stops and starts again every 4 minutes, before the phone slows
  it down, so that it keeps the gaps measured at full rate.

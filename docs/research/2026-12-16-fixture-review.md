# 2026-12-16 — Fixture review: replaying both sessions

Consolidated result: [`../PROTOCOL.md`](../PROTOCOL.md). Before the fixtures of both sessions
enter `probes/thermomix-sensor/fixtures/`, every scenario of the stage 2 OpenSpec change
(`add-core-library`) was checked against them. Times are relative to each session's T+0:00, as in
the two earlier logs. No new capture was made.

## Method

The frames of both sessions were replayed offline, with the rules of `PROTOCOL.md`: 1,614 frames
from the desk session, 5,229 from the TM7 cook.

## Findings

| Question | Result | Consequence |
| --- | --- | --- |
| Do all `EstimatorCookStatus` checksums pass? | Yes: 1,200 of 1,200 (desk) and 3,954 of 3,954 (cook) | Checksum rule confirmed |
| Do `ProbeTemp` and `EstimatorCookStatus` agree within 1 s? | At rest, always. During the cook, 47 of 1,259 pairs differ, by up to 4.6 °C, because the core and ambient rise between two frames | The driver takes temperatures from `EstimatorCookStatus` first |
| Which `ProbeTemp` does a status frame carry? | The latest one received, for 3,949 of 3,954 status frames | Same |
| What is the remaining time at rest? | 0, not `0xFFFFFFFF`, in every state `00` frame of both sessions | 0 means none outside states `02` and `06` |
| What is the elapsed cooking time after the cook resets? | `0xFFFFFF7F`, that is −129 as a signed value, while the setup counter reads 0. Cooking had started 129 s after the setup | Read the field as signed; negative means none |
| How long after docking does the charger disconnect? | 4.0 s (desk) and 4.1 s (cook) after `StatusCmd` `01`, about 5.5 s after `M+Battery` `500080` | Fixtures gain a `disconnected` event |
| How does the TM7 round the remaining time? | 2,671 s showed as 45 min, 2,382 s as 40 min | Nearest or upper minute, not lower |

## The charger's estimates, replayed

31 estimates, from T+9:07 (7 min after cooking started) to the target at T+28:43, one every 32 s
(median; 32 to 58 s). For each new estimate, the correction is the gap between the estimate and
where a local countdown of the previous one would stand.

- The first estimate, 44 min 31 s, was 25 min too long.
- The first five corrections exceed 2 minutes (−4 min 17 s, −3 min, −2 min 2 s, −2 min 16 s,
  −2 min 30 s), all within 3 minutes of the first estimate.
- From T+12:19 on, every correction stays under 2 minutes; three of them go up, by a few seconds.

Smoothing every correction over 30 s would make the countdown run up to 9 times faster than the
clock at the start. Hence the two display modes of the stage 2 change: "about" a rounded time
while the corrections exceed 2 minutes, then a smoothed countdown.

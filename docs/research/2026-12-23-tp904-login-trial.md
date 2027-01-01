# 2026-12-23: TP904, login trial

Task 1.1 of [`add-driver-writes`](../../openspec/changes/add-driver-writes/tasks.md): the trial
its [design](../../openspec/changes/add-driver-writes/design.md) plans, from the Mac bench
([`tools/ble-lab/README.md`](../../tools/ble-lab/README.md)). The bench wrote on `fff1` only the
frames that design documents, from a fixed list, and stopped at the first unexpected answer. Raw
captures stay outside the repository. The replayed login is the constant the driver writes and
the probe's [README](../../probes/thermopro-tp904/README.md) documents;
no address or identifier is reproduced here.

## Conditions

- The same TP904 as in [`2026-12-23-tp904-silent-subscription.md`](2026-12-23-tp904-silent-subscription.md),
  both probes plugged in at room temperature.
- No other client: the vendor apps on the Mac and on the phone were not running.
- Two connections, ten seconds apart: (a), then (b). Each subscribed to `fff2`, then wrote with
  response on `fff1` and waited up to 3 s for each answer.

## Results

| Trial | Login written | Login answer | Rest of the sequence | Link |
| --- | --- | --- | --- | --- |
| (a) | a login the vendor app had written in an earlier session, replayed byte for byte | `01 02 0A 26 33`, the answer the app got | every command answered as in the app's sessions | held 240 s, until the bench closed it |
| (b) | `01 09`, nine zero bytes, checksum `0A` | `01 02 0F 26 38` | not sent: the bench stopped at this answer | closed by the bench after 0.2 s |

Trial (a) wrote, in this order: `26`, `24` for probes 1 and 2, `23` for probes 1 and 2, `24` for
probes 1 to 6, `41`, `25`. The `24` answers were the same before and after the two `23` writes
(`00 FF FF FF FF` for every probe), so the `23` writes left the probe's state as it was.

### Readings after the login

After the last command the bench wrote nothing more. The probe then pushed a new frame on `fff2`
by itself, 11.3 s after the connection and then mostly every 0.8 to 2.0 s (138 frames in 228 s,
1.66 s on average), until the bench closed the link. Two gaps stand out: 18.0 s after the frame at
92.5 s and 7.6 s after the one at 152.5 s. Whether the probe paused or the bench missed
notifications is not known.

```text
30 0F 55 0C 00 01 89 01 89 FF FF FF FF FF FF FF FF AC
```

- Same layout as every other frame: command `30`, length `0F`, 15 payload bytes, then the sum of
  the previous bytes modulo 256 (`AC`). The two bytes after the checksum in each 20-byte
  notification are buffer leftovers, as in the app's sessions.
- `01 89` and `01 89` read as 18.9 °C for probes 1 and 2, in the same BCD form as the `25`
  answer (`01 88`, 18.8 °C). Over the 228 s, each of the two values moved between `01 88` and
  `01 89`, as the display does at room temperature.
- `FF FF` for the four other slots: no probe plugged in, as in the `25` answer.
- `55 0C 00`: unknown. `55` (85) also appears in the `26` answer; a battery level is a
  hypothesis, not tested.

| Finding | Evidence | Status |
| --- | --- | --- |
| A replayed login is accepted | answer `01 02 0A 26 33`, same as the app's; the commands answered; readings pushed | established on one probe, one login, one day |
| A login of nine zero bytes is refused | answer `01 02 0F 26 38`; `0A` and `0F` read as accept and refuse | established for that frame; the meaning of `0F` is a hypothesis |
| After login and the sequence, the probe pushes readings every ~1.7 s without any further write | 138 `30` frames in 228 s | established |
| After login, the link holds without writes | 240 s, closed by the bench, not by the probe | established for 240 s |
| A `30` frame carries the six probe slots in BCD tenths of a degree, `FF FF` for an empty slot | values matching the display and the `25` answer | established for two slots at room temperature; negative and high values untested |
| The accepted login still works after the probe is switched off and on | replay below: answer `01 02 0A 26 33` | established for one power cycle |
| The login alone is enough: no other write is needed for readings | replay below: 160 `30` frames, the first 0.8 s after the login | established for 240 s |

## Replay after a power cycle

The maintainer then switched the TP904 off and on. The bench connected again, subscribed to
`fff2` and wrote the login of trial (a), byte for byte, and **nothing else**: unlike trial (a),
none of the app's other commands. It then only listened for 240 s and closed the link itself.
Recording: [`probes/thermopro-tp904/fixtures/2026-12-23-power-cycle.jsonl`](../../probes/thermopro-tp904/fixtures/2026-12-23-power-cycle.jsonl).

- The login, written 0.05 s after the subscription, was answered 0.07 s later with
  `01 02 0A 26 33`, the accepting answer.
- The first `30` frame came 0.8 s after the login; 160 followed, the last at 239.6 s. The probe
  pushed one every 1.5 s (median), with no gap over 3 s: unlike trial (a), no long gap.
- The link held 240 s and was closed by the bench. No other notification than the login's
  answer and the `30` frames.
- Every frame was the same, both probes at room temperature:

```text
30 0F 53 0C 00 01 85 01 86 FF FF FF FF FF FF FF FF A3
```

  18.5 °C and 18.6 °C. The first payload byte is `53` (83) where trial (a) had `55` (85), an hour
  earlier. A battery level stays a hypothesis.

## What this decides

The [design](../../openspec/changes/add-driver-writes/design.md#decisions) planned three outcomes;
this is the second: (b) fails, (a) passes. The login is neither fixed (the app wrote two
different logins in two sessions, both accepted) nor free (zero bytes are refused). Which logins
the probe accepts, and whether one login keeps working across power cycles or on another TP904,
is not known.

The replay after a power cycle answers the first open point: the accepted login keeps working,
and alone it starts the readings. The maintainer decided on that ground that the driver writes this
login as a constant, documented in
[`probes/thermopro-tp904/README.md`](../../probes/thermopro-tp904/README.md#login).

Still open:

- whether another TP904 accepts the same login, and how the app derives it;
- whether the probe accepts it from a second client;
- what the TP904 does with a login it refuses, beyond answering `0F`.

*Later the same day, the maintainer decided that the driver writes this login as a constant: the
TP904 sends no challenge, and the login works in a later session and after a power cycle. Whether
another TP904 accepts it stays open; the README's
[Login](../../probes/thermopro-tp904/README.md#login) section records it.*

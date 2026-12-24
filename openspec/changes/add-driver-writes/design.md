# Design

## Context

Every driver so far only reads and subscribes. The TP904 stays silent until a client writes to
`1086fff1-3343-4817-8bb2-b32206336ce8` (handle 0x0018, read and write) and answers on
`1086fff2-3343-4817-8bb2-b32206336ce8` (handle 0x001A, read and notify).

**How the frames were learned.** The vendor app "ThermoPro BBQ", run on a Mac, was recorded on
2026-12-23 with Apple's PacketLogger, which decodes the Mac's own HCI traffic, while it connected
twice to the maintainer's TP904. Nothing was decompiled, and no vendor document was read. The raw
trace stays in the maintainer's private captures.

## The frames

Established on 26 frames over two connections, unless marked otherwise.

- **Layout**: `command, length, payload[length], checksum`, where the checksum is the sum of every
  preceding byte modulo 256. Each write on `fff1` is answered by one notification on `fff2`
  carrying the same command. Notifications are always 20 bytes: the bytes after the checksum are
  left over from a buffer and carry no meaning (hypothesis, strong: they repeat earlier bytes).
- **Login**, command `0x01`: `01 09 n1 … n9 cs`. The nine bytes `n1 … n9` differed between the two
  connections; the TP904 sent nothing before the login, so they answer no challenge. They contain
  neither the TP904's address nor anything from its advertisement. The answer was the same both
  times: `01 02 0A 26 33`. Whether the TP904 checks `n1 … n9` is unknown: the bench trial below
  decides it.
- **Commands the vendor app sends next**, in this order, about 60 ms apart, each answered before
  the next:

| Write | Answer | Meaning |
| --- | --- | --- |
| `26 00 26` | `26 05 0C 0C 55 03 0F AA` | unknown, likely device information (hypothesis) |
| `23 06 pp 00 FF FF FF FF cs`, pp = 01, 02 | `23 02 pp 00 cs` | acknowledged setting for probe pp, `FF` meaning none (hypothesis); the app sends it unchanged on every connection |
| `24 01 pp cs`, pp = 01 … 06 | `24 06 pp 00 FF FF FF FF cs` | reads back probe pp's setting (hypothesis) |
| `41 00 41` | `41 03 28 10 26 A2` | unknown |
| `25 00 25` | `25 0E` + 14 bytes + `cs` | readings: a 2-byte header, then six probes as 2 BCD bytes each in tenths of a degree, `FF FF` for an empty socket (hypothesis, strong: `01 88` read 18.8 on both plugged probes at room temperature) |

After this sequence, the link stayed up for nearly 4 minutes with no further frame, at a steady
temperature, until the app quit; without a login it ended after about 29 seconds.

## Bench trial

From the Mac bench, the vendor app quit and the phone app away from the TP904, so that the bench
is its only client. The bench writes nothing on `fff1` but the frames above:

1. **(a) Replay**: a login captured from the vendor app, byte for byte, then the five commands.
2. **(b) Constant**: `01 09 00 00 00 00 00 00 00 00 00 0A`, then the five commands.

For each: the answer to the login, the readings received, and how long the link holds without
further writes. The trial stops at the first unexpected answer. Its results go to a research log
with no captured login and no address.

## Decisions

- **The outcome sets the driver's login.** (b) answered like the app: the driver sends the
  constant login. Only (a) answered: the driver replays one captured login, which the maintainer
  approves as the TP904 protocol section's documented value. Neither: the TP904 checks a secret,
  and the driver stops; learning it would need decompiled material.
- **Writes are data, like the rest of the connection script.** A write carries the characteristic
  and the exact bytes, both from the probe's protocol document, so that a test can audit them and
  every client carries them out the same way. Frames that depend on a reading, if any appear,
  would come through their own change.
- **The setting commands are sent as the app sends them.** `23` repeats on every connection what
  the app already wrote; the driver sends it unchanged until a capture shows it can be left out.

## Risks / Trade-offs

- [The `23` frames may clear an alarm set on the TP904's own buttons] → the bench trial reads `24`
  before and after; a driver that should not clear one drops `23` once a capture shows the TP904
  still answers without it.
- [A firmware update may start checking the login] → the driver's tests pin the documented
  answer; an unknown answer ends the session as a protocol error, not as silence.

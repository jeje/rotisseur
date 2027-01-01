# Diagnostics

What the Android app writes to logcat, and how to read it over adb. Nothing here leaves the phone
another way: no file of the app's own, no share, no upload. Every command runs on the computer
the phone is connected to, release build included.

| Tag | Level | What it writes | Default |
| --- | --- | --- | --- |
| `GattProbeLink` | warning | Each frame the driver rejects, with its problem ([`PROBLEM-CODES.md`](PROBLEM-CODES.md)) | Always on |
| `RotisseurFrames` | debug | The raw frame log: every frame received from a probe, in hex | Off |

## Rejected frames

```bash
adb logcat -s GattProbeLink
```

A cook with no line under this tag had no frame rejected.

## Raw frame log

Every frame the app receives from a probe, one line each, so that a cook followed with the release
build can settle what the protocol document leaves open (`frame-log` in `openspec/specs/`). It is
off until adb enables it, and writes nothing while off.

### Check before enabling

```bash
adb shell getprop | grep -E 'log\.tag(\.RotisseurFrames)?\]'
```

It should print nothing; the phone's own `log.tag.*` properties for other tags do not match. A
`log.tag` or `persist.log.tag` property with no tag after it, set to `DEBUG` or `VERBOSE`, enables
every tag that has no property of its own, this one included, before any command below.

### Enable

```bash
adb shell setprop log.tag.RotisseurFrames DEBUG
```

The app reads the property on each frame: no restart, and the log can start in the middle of a
cook. Its times still count from the link's first connection.

### Read

Start reading before the cook, and keep the file outside the repository:

```bash
mkdir -p ~/rotisseur-captures
adb logcat -v raw -s RotisseurFrames:D > ~/rotisseur-captures/frames.jsonl
```

`-v raw` drops logcat's own date and time. The probe sends about one frame a second, so a two-hour
cook writes about 10,000 lines, under 2 MB. Follow one probe while capturing: every probe followed
writes under the same tag, with times from its own first connection, and a line does not say which
probe it comes from.

If the reading stops, adb dropped. Start it again into a second file, `frames-2.jsonl`: logcat
first prints what its ring buffer still holds, then follows. The two files share lines;
`awk '!seen[$0]++' frames.jsonl frames-2.jsonl` merges them in order. The buffer is shared with
every app on the phone: `adb logcat -g` reads its size and `adb logcat -G 16M` raises it; note the
size first and put it back after.

### Disable

```bash
adb shell setprop log.tag.RotisseurFrames INFO
```

A restart of the phone disables it too.

### Lines

One JSON object per line:

```text
{"t":0.000,"event":"connected"}
{"t":0.120,"event":"mtu","mtu":247}
{"t":1.450,"char":"EstimatorCookSetup","len":7,"hex":"…"}
{"t":547.215,"char":"EstimatorCookStatus","len":31,"hex":"…"}
{"t":5400.000,"event":"disconnected"}
```

- `t`: seconds since the link's first connection, with three decimals; it keeps counting across
  reconnections. It starts again from 0 when the app follows the probe anew, after the system
  restarted the app for instance: a new part of the capture starts there. Never a time of day.
- `char`: the characteristic's name in its probe's protocol document, [`PROTOCOL.md`](PROTOCOL.md)
  § 3 for the Thermomix Sensor, or its UUID when the driver does not name it.
- `len`: the frame's length in bytes, which shows at once a frame cut short by the MTU.
- `hex`: the frame's bytes, in lowercase hexadecimal.
- `event`: `connected`, `mtu` with the MTU granted, and `disconnected` when a connection that had
  opened ends, whether the probe, Android or the app ends it.

The lines hold probe readings only: no address, device name or serial. The connection script reads
and subscribes to the same characteristics with the log on or off.

### From a capture to a fixture

A capture becomes a fixture candidate once `len` and the `connected` and `mtu` events, which the
fixture format does not take, are dropped:

```bash
jq -cR 'fromjson? | select(.event != "connected" and .event != "mtu") | del(.len)' \
  ~/rotisseur-captures/frames.jsonl > ~/rotisseur-captures/candidate.jsonl
```

`fromjson?` skips logcat's own lines, such as `--------- beginning of main`. A fixture's `t` counts
from the T+0:00 its research log defines, which may differ from the first connection. The
candidate enters `probes/` only after the maintainer's review
([`probes/thermomix-sensor/fixtures/README.md`](../probes/thermomix-sensor/fixtures/README.md)).

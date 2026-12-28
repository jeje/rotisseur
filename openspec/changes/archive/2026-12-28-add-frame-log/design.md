# Design

## Context

The Android app follows a probe through `GattProbeLink`, which hands each frame, with a reading
of `SystemClock.elapsedRealtime()`, to `:monitoring` and from there to the core's `ProbeMonitor`.
Nothing keeps the bytes: the phone's HCI log needs root, and a bug report holds only the last
minutes. The release build is the only one on the phone during a cook, and it is not debuggable,
so `run-as` and anything gated on `BuildConfig.DEBUG` are out. The maintainer's worker reads the
phone over adb, and nothing may leave the phone another way.

The recorded fixtures under `probes/` are JSON lines, `{"t":…,"char":"ProbeTemp","hex":"…"}`, with
the names of `thermomix_sensor::characteristic::NAMES`, which only the driver's crate and the
core's tests reach. The core is `no_std` and allocates nothing.

## Goals / Non-Goals

**Goals:**

- Every frame of a cook followed with the release build, readable over adb, with no change to
  what the app shows or does.
- Off by default, enabled and disabled from adb, nothing written while off.
- Lines that read like a fixture, with no address, name or time of day.
- The lines written once, in the core, so that the Mac app and the gateway can write the same
  ones later.

**Non-Goals:**

- Subscribing to more characteristics, or any change to the connection script.
- A setting, a screen, a file, a share or an upload.
- Changing the fixture format or the testkit.

## Decisions

### Enabled by the log tag's system property

The app writes a line only when `Log.isLoggable("RotisseurFrames", Log.DEBUG)` holds. Android sets
every tag at `INFO` by default, and `adb shell setprop log.tag.RotisseurFrames DEBUG` raises this
one; `setprop log.tag.RotisseurFrames INFO` lowers it again, and a restart clears it. The check runs
on each frame, so the log starts and stops in the middle of a cook without restarting the app.

- It works in the release build, needs no component, permission or storage of the app's own,
  and only the shell or the system can set the property: no app, and no gesture in the app,
  turns it on.
- Alternatives: a build flag fails the release build; an exported receiver or activity exposes a
  component and keeps a setting that can be forgotten on; a flag file needs `run-as`, which the
  release build refuses; reading a `debug.*` property needs a hidden API.

### The core writes the lines

A `frame_log` module in `rotisseur-core` holds the origin of the times and the driver's names,
and gives each event a `Line` that implements `core::fmt::Display`: it formats on demand, without
allocating, so the core stays `no_std` and a client that writes nothing pays nothing. The
bindings wrap it in a `FrameLog` object, made from a driver's key, whose methods return the line
as a `String`; the app's `FrameLogcat` only checks the tag and writes.

- The app keeps no format of its own, and the gateway or the Mac app can reuse the module.
- Alternative: format in Kotlin, with the names given through `DriverInfo`. Simpler for this
  pull request, but the format would be written again by each client.

### Names come from the driver contract

`Driver::characteristic_names` returns each characteristic the driver knows with the name of the
protocol document. The Thermomix Sensor returns its eight names, `AnyDriver` forwards them, and
the core's tests read the recordings' names through it instead of matching on the driver. A
characteristic no driver names is written by its UUID. A test checks that the names need no JSON
escaping, since the line puts them between quotes as they are.

### Times from the first event

The origin is the clock reading of the first event the frame log sees, which is the link's first
connection, and stays for the whole link: times keep counting across reconnections, and the
saturating `Timestamp::millis_since` gives `0.000` to a reading before the origin. The time is
written as seconds with three decimals, `547.215`, like a fixture's `t`. The clock is
`SystemClock.elapsedRealtime()`, which the time of day does not move.

The frame log's `connected` is called even while the log is off, so that the origin is the first
connection when the log is enabled later; it is one call per connection. Frames, disconnections
and the MTU call the core only when the log is on.

### Line format

```text
{"t":0.000,"event":"connected"}
{"t":0.120,"event":"mtu","mtu":247}
{"t":1.450,"char":"EstimatorCookSetup","len":7,"hex":"…"}
{"t":547.215,"char":"EstimatorCookStatus","len":31,"hex":"…"}
{"t":5400.000,"event":"disconnected"}
```

One JSON object per line, under the tag alone. `len` says at once whether a frame arrived cut by
the MTU. A capture becomes a fixture candidate by dropping `len` and the `connected` and `mtu`
events, which the testkit does not read, with the `jq` command of `docs/DIAGNOSTICS.md`; it enters
`probes/` only after the maintainer's review. `adb logcat -v raw` drops logcat's own time of day.

## Risks / Trade-offs

- [A global `log.tag` property set to `DEBUG` or lower enables every tag, this one included] →
  `docs/DIAGNOSTICS.md` checks it with `getprop`; it is a developer's setting, and the log still
  goes to logcat only.
- [Logcat's ring buffer drops old lines during a two-hour cook] → about 1.5 lines a second, around
  150 bytes each; the documented reading streams to a file from the start, and `logcat -G` grows
  the buffer.
- [Any app with `READ_LOGS`, or the shell, can read the frames] → they hold probe readings only,
  no address, name or time of day; no app on a stock phone holds `READ_LOGS` without adb.
- [A frame line costs an allocation and a JNI call while the log is on] → about one a second, only
  while a developer asked for it.

## Open Questions

- Should the connection script subscribe to `ProbeBattery`, `ProbeRssi` and `ChargerTemp`, so that
  the battery follow-up covers the probe too? Out of scope here; it changes the driver.
- Should the fixture format take `len` and the `connected` event, so that a capture needs no
  conversion?

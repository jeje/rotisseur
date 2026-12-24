# Proposal

## Why

Roadmap stage 3, Android app v1, direct mode, with the stage 4a gateway kept level with it. A
driver rejects a frame it cannot decode, and both clients then go on in silence: the app drops the
rejection, the gateway writes one warning line to its log. Until the MTU fix, every status frame
reached a phone cut to 20 bytes and was rejected, so the app never had the time left or the
probe's signal, and nothing on the phone said so. A chronic rejection must show, with a short code
the person can pass on to the developer.

## What Changes

- The core counts, for each kind of frame a driver decodes, the frames rejected in a row, and
  reports a frame problem once three in a row are rejected: its code (F1 for a frame of the wrong
  length, F2 for a damaged one), the kind of frame, and how many. A frame of that kind that the
  driver accepts clears it. A frame the driver does not decode neither counts nor clears.
- Each driver names what each characteristic it decodes carries: temperatures, cook status, cook
  setup or battery.
- The probe monitor of the bindings gives the frame problem, the same as the core's.
- The cook screen shows an amber chip, "Incomplete data · F1", under its state chip while a frame
  problem lasts. Tapping it opens a sheet that says what is missing and gives the code to copy,
  for example `F1 · status · 122`, with no device address or serial.
- The gateway publishes the same problem as a diagnostic entity, `incomplete_data`, through the
  C ABI.
- The app writes each rejected frame to its log, with its code, for adb.
- `docs/PROBLEM-CODES.md` lists the codes. The roadmap gives stage 6 a diagnostic screen.

## Capabilities

### New Capabilities

- `frame-problems`: how the core turns rejected frames into a frame problem that every client
  shows the same way: the count, the threshold, what clears it, and the codes.

### Modified Capabilities

- `probe-drivers`: a driver names the content of each characteristic it decodes.
- `core-bindings`: the probe monitor gives the frame problem.
- `cook-screen`: the incomplete data chip and its sheet.
- `gateway-home-assistant`: the incomplete data entity.

## Out of scope

- The diagnostic screen with "Copy the report" (decision D-164, option C): stage 6.
- Codes for link failures: a failed read (L1), a failed subscription (L2), a refused MTU (M1), a
  probe forgotten for want of a driver (P1). They come with the diagnostic screen.
- The probe list ("Your probes"), the notification and its alerts: unchanged.
- A debug build that asks for the default MTU to cause F1 on purpose.
- Rejected frames' effect on the snapshot, the link state and the cook progress: unchanged.

## Impact

- `core/domain`: a `frame_problems` module, and in the driver contract a `FrameContent` enum, a
  `Driver::frame_content` method and the codes of `FrameError`.
- `core/drivers/thermomix-sensor`: its four characteristics named; tests on cut and damaged
  fixture frames.
- `core/rotisseur`: `AnyDriver` forwards the method; the gateway counts and publishes the problem.
  Pull request 30 (the TP904 driver) must name its characteristics too.
- `core/uniffi`: `FrameProblem` and `ProbeMonitor::frame_problem`.
- `core/c` and `esphome/components/rotisseur`: one more entity bit and field in the C header, a
  text sensor in the component, its row in the component's README. Overlaps the package work of
  stage 4b in `__init__.py` and the README.
- `android`: the chip, the sheet, the copy, English and French strings, the log line, new
  reference screenshots rendered in CI. French strings overlap pull request 33 in
  `values-fr/strings.xml`.
- Docs: `docs/UX.md`, `docs/PROBLEM-CODES.md`, `CONTEXT.md`, `README.md`, `docs/ROADMAP.md`,
  `AGENTS.md`'s reading table.

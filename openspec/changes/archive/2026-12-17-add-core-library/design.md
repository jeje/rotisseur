# Design

## Context

See `proposal.md` for the motivation. Two clients decode probe frames: the Android app in direct
mode and the ESPHome gateway. The macOS app and the app in gateway mode receive values only. The
gateway runs on ESP32 boards, including classic ESP32 chips (Xtensa) with 520 KB of RAM.

## Goals / Non-Goals

**Goals:**

- One decoding implementation per probe, used by the app and the gateway.
- Behaviour checked against recorded fixtures, with a deterministic clock.

**Non-Goals:**

- WebAssembly: it would need a runtime both on Android and on the ESP32, for no gain over native
  code.

## Decisions

### Core technology: decided by a spike

The change opens with a spike that builds the Thermomix Sensor decoder both ways and records the
choice in `docs/decisions/0002-core-technology.md`. The spike is time-boxed to two working
sessions for both options together; its code is thrown away once the choice is recorded.

- **Rust core**: exposed to Kotlin and Swift through UniFFI, and to the ESPHome component as a C
  library. Xtensa chips need Espressif's Rust toolchain, so the component would ship prebuilt
  libraries per chip family, built by CI.
- **Kotlin Multiplatform core**: the ESPHome C++ decoder is generated from the probe description
  in `probes/`, and CI fails when the generated code is out of date.

Criteria: one fixture-checked implementation; ease of use of the ESPHome component for other
people; build complexity in CI.

Decided: **Rust core**, recorded in `docs/decisions/0002-core-technology.md`.

### Fixtures

`probes/<probe>/fixtures/` holds:

- one JSON Lines file per recorded session: one line per frame, with its time in seconds relative
  to the start of the session, its characteristic and its bytes in hexadecimal; and one line per
  link event (`{"t": …, "event": "disconnected"}`), so that docking can be replayed;
- recorded advertisements with unit identifiers masked, and synthetic ones for devices that must
  be ignored, marked as synthetic (real neighbouring devices are personal data);
- `expected.json`: the values a handful of key frames must decode to, written from
  `docs/PROTOCOL.md` and cross-checked against what the Thermomix screen showed. Expected values
  are not generated for every frame: a generator would only repeat the decoder under test.

### Probe descriptions

A machine-readable description of each frame (characteristic, fields, scale, checksum) in
`probes/<probe>/` is needed only if the spike chooses Kotlin Multiplatform, to generate the C++
decoder. With a Rust core, the Rust driver is the single implementation and `probes/<probe>/`
keeps the fixtures and a README pointing to it.

### Cook progress lives in the core

Countdown, smoothing and end time are computed once in the core, so the app notification, the
gateway outputs and the Mac show the same time. They run on a monotonic clock the client passes:
a wall clock can be set or synchronised during a cook, and would freeze or empty the countdown.
Clients turn the end into a time of day only to show it.

The display has two modes. Replaying the recorded cook showed why: the charger's first estimates
are pessimistic (the first one by 25 minutes) and drop by 2 to 4 minutes every 32 seconds for the
first 3 minutes; after that, corrections stay under 2 minutes. An approximate mode ("about 45
min") avoids false precision while estimates settle; the precise mode then smooths the small
corrections. Smoothing the large ones instead would make the countdown run up to 9 times faster
than the clock.

### Drivers behind one type: written out while there is one driver

`rotisseur-core` puts every driver behind `AnyDriver` and `AnySession`, two enums matched in each
method of the contract. No macro generates them while there is one driver: it would save no line
and would hide the dispatch. With the second driver, a `macro_rules!` that lists each driver once
generates both enums, their implementations and `DRIVERS`.

Decoding tests stay plain functions, one `#[test]` per spec scenario. Helpers that depend only on
the contract (replay a recording into a session, decode one frame, read the snapshot) move to
`rotisseur-testkit` with the second driver, when two drivers show what they share.

## Risks / Trade-offs

- [Rust: the Xtensa toolchain burdens contributors] → prebuilt libraries in releases; the
  component consumes them without a Rust toolchain.
- [Kotlin Multiplatform: generated C++ drifts from the description] → CI regenerates and compares.
- [Few fixtures: one fish cook, one desk session] → meat cooks are a protocol follow-up; their
  frames join the fixtures as they come.
- [The 2-minute and 5-minute thresholds rest on one cook] → replay every new recorded cook through
  the display rules, and revisit the thresholds in a later change if they misbehave.
- [The thresholds, the 30-second smoothing and the rule that tells a new estimate rest on one
  probe's estimator: one estimate every 32 s, repeated every second] → revisit them at stage 5,
  when the core's own estimator becomes a second source of estimates. Whatever depends on the
  source then moves out of the shared rules. With one source, any such split would be a guess.
- [An estimate recomputed to the same value cannot be told from a repeated status, as the probe
  repeats its estimate every second] → the display keeps counting down; when it falls behind, the
  next differing estimate brings it back, within 32 to 58 seconds in the recorded cook. A status
  that tells recomputations apart would need a protocol finding first.
- [The `probe-drivers` tests read the Thermomix Sensor's fixtures only, and `corrupted_frame`
  feeds them to every driver in `DRIVERS`; the cook progress replay opens a Thermomix Sensor
  session directly] → with the second driver, a table gives each probe its own fixtures, and the
  replay goes through the test kit.

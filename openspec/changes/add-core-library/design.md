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
choice in `docs/decisions/0002-core-technology.md`:

- **Rust core**: exposed to Kotlin and Swift through UniFFI, and to the ESPHome component as a C
  library. Xtensa chips need Espressif's Rust toolchain, so the component would ship prebuilt
  libraries per chip family, built by CI.
- **Kotlin Multiplatform core**: the ESPHome C++ decoder is generated from the probe description
  in `probes/`, and CI fails when the generated code is out of date.

Criteria: one fixture-checked implementation; ease of use of the ESPHome component for other
people; build complexity in CI.

### Probe descriptions and fixtures

`probes/<probe>/` holds a machine-readable description of each frame (characteristic, fields,
scale, checksum) and `fixtures/`: recorded frames as JSON Lines, one frame per line with its time
relative to the start of the session, its characteristic and its bytes in hexadecimal, plus the
values each frame must decode to. Unit identifiers are masked before a fixture is committed.

### Cook progress lives in the core

Countdown, smoothing and end time are computed once in the core, so the app notification, the
gateway outputs and the Mac show the same time.

## Risks / Trade-offs

- [Rust: the Xtensa toolchain burdens contributors] → prebuilt libraries in releases; the
  component consumes them without a Rust toolchain.
- [Kotlin Multiplatform: generated C++ drifts from the description] → CI regenerates and compares.
- [Few fixtures: one fish cook, one desk session] → meat cooks are a protocol follow-up; their
  frames join the fixtures as they come.

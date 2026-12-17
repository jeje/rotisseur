# Tasks

## 1. Core technology

Time box: two working sessions for 1.1 and 1.2 together. At the end of the second session, the
choice (1.3) is made with what is known, even if one option is unfinished. The spike code is
deleted once the choice is recorded.

- [x] 1.1 Spike, Rust: Thermomix Sensor decoder exposed through UniFFI to Kotlin, and linked into
  an ESPHome external component built for a classic ESP32 — verify: both decode the rest frame
  of the fixtures to 20.625 °C and 23.0 °C
- [x] 1.2 Spike, Kotlin Multiplatform: the same decoder, with the C++ decoder generated from
  `probes/thermomix-sensor/` — verify: same check as 1.1
- [x] 1.3 Record the choice in `docs/decisions/0002-core-technology.md` — verify: maintainer
  approval on the pull request

## 2. Model and driver contract

- [x] 2.1 Brand-free model with channels, cook status and capabilities — verify: tests for every
  `probe-model` scenario, including the architecture test
- [x] 2.2 Driver contract: discovery filter, connection script, decoding, checksum rejection —
  verify: tests for every `probe-drivers` scenario

## 3. Thermomix Sensor driver

- [x] 3.1 If the spike chose Kotlin Multiplatform: probe description in `probes/thermomix-sensor/`
  covering every established field of `docs/PROTOCOL.md` § 4.1, § 4.2 and § 4.7; with Rust: a
  README there pointing to the driver — verify: maintainer review
- [x] 3.2 Driver: discovery, temperatures, states, remaining and elapsed time, target, checksum,
  docking — verify: fixture tests for every `thermomix-sensor-driver` scenario, and every frame of
  `expected.json`

## 4. Cook progress

- [x] 4.1 Countdown, approximate and precise modes, smoothing, estimating, end time, target
  reached — verify: deterministic-clock tests for every `cook-progress` scenario, including the
  replay of the recorded cook

## 5. Integration

- [x] 5.1 `just core-test` added to `just check` and CI — verify: CI gate green on the pull request
- [x] 5.2 Stage 2 exit check: `just core-test` green on every fixture, and `just check` passes

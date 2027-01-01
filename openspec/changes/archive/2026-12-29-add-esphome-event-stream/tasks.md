# Tasks

## 1. The six entities and their names

- [x] 1.1 In `core/rotisseur/src/gateway.rs`, the entities `Estimate`, `ElapsedCookingTime`,
  `Battery`, `ProbeSignal`, `LinkSignal` and `Driver`, their raw values in `Entities` (the estimate
  and the elapsed cooking time in seconds, the battery in percent, the two signals in dBm, the
  driver's key), published when they change, the driver once at the first publication, and
  `Changed` on 16 bits; `Gateway::signal_due` every `SIGNAL_INTERVAL_MILLIS` while connected and
  `Gateway::on_signal` — verify: gateway tests on the recorded cook read each value at each step,
  published once per change, unknown without a value, the driver at the first publication only,
  and the link signal due every 5 s while connected, unknown on 127 and after the connection
- [x] 1.2 `Entity::name` and `Entity::from_name`, the reverse of `cook_state_name`,
  `link_state_name` and `incomplete_data_name`, and a test that the thirteen names are those of
  `esphome/README.md` — verify: round-trip tests over every entity and every state pass
- [x] 1.3 The C interface: the five numbers, NaN when unknown, the driver's key as text, `changed`
  on 16 bits, six `ROTISSEUR_CHANGED_*` constants, `rotisseur_gateway_signal_due` and
  `rotisseur_gateway_on_signal`; the header generated again with `just c-header` — verify:
  `just core-test` passes, the size test included
- [x] 1.4 The component: the five sensors and the text sensor in `__init__.py` (the estimate
  diagnostic and disabled by default, the elapsed cooking time enabled without a state class, the
  battery diagnostic, the two signals diagnostic and disabled by default, the driver diagnostic),
  published in `thermomix_sensor.cpp` with the elapsed cooking time before the cook state; the
  link's signal read with `esp_ble_gap_read_rssi` when the core says it is due, and its result
  taken from the GAP event handler for the board's own peer; their
  blocks in `esphome/rotisseur.yaml` and `esphome/example.yaml`; their rows in the README's
  entities table — verify: `just esphome-check` compiles the package for each chip, and the entity
  check passes
- [x] 1.5 The probe's `device_id` in `__init__.py`, given to each of its entities that names no
  device; test configurations for two probes in two devices, two probes under the same names on one
  device, and an entity that names its own device; the README's several-probes guidance and entity
  ids rewritten for devices — verify: `just esphome-check` validates each case with the result its
  `# Expect:` line gives
- [x] 1.6 A warning at validation when a probe's entity carries a name other than its standard
  one, or names another device than its probe's, and a test configuration for each — verify:
  `just esphome-check` validates them, and ESPHome's output carries each warning

## 2. The event stream

- [x] 2.1 A test configuration that adds a `web_server` block to the package — verify:
  `just esphome-check` compiles it, and the package's own configuration still holds no web server
- [x] 2.2 An "Event stream" section in `esphome/README.md`: the block, with `auth`; the `/events`
  address; one example event per kind of entity; the unknown values; the local-network warning;
  the standard names a client relies on, and renaming an entity in Home Assistant rather than in
  the configuration; an entity's id on a probe's device; the recorder's `exclude` for the elapsed
  cooking time; which release brings the six new entities — verify: `just repository-check`
  passes

## 3. The relay

- [x] 3.1 `LinkTracker::with_silent_after` in `core/domain/src/link.rs` — verify: a test with a
  30 s threshold on the test clock turns silent at 30 s, not before
- [x] 3.2 `core/rotisseur/src/relay.rs`: the relay for one probe's device, the latest value of each
  of its entities, the snapshot it rebuilds with the battery and the signal, the link signal, the
  link from the gateway's link state and the stream, the relayed frame problem, and the probe a
  Driver event names — verify: unit tests for each scenario of the `gateway-relay` spec, on the
  test clock
- [x] 3.3 The round trip in `rotisseur-core`: the recorded cook through a gateway, its published
  entities into a relay, against the same frames given directly to the core — verify: the test
  passes with the tolerances of the spec, and `just core-test` builds the crate without std

## 4. The probe monitor

- [x] 4.1 `serde_json` as a runtime dependency of `rotisseur-uniffi`; the event's data read into
  an entity and its value — verify: tests on events written as ESPHome's web server writes them,
  null, `NA`, empty text, `unknown`, a log line and text that is not JSON included
- [x] 4.2 `on_event_stream_opened` with the probe's device, `on_event_stream_event` and
  `on_event_stream_closed` on `ProbeMonitor`, the accessors unchanged, and `link_signal`; the
  function `event_stream_probe` — verify: the recorded cook written as SSE events through a
  monitor gives what the frames give, within the spec's tolerances, a second probe's events on
  another device change nothing, the link signal follows the gateway's and is none on frames,
  `event_stream_probe` passes the spec's scenarios, and the existing monitor tests pass
  unchanged
- [x] 4.3 The Kotlin bindings generated again — verify: `just android-check` builds and tests
  them

## 5. Documentation

- [x] 5.1 "Relay" and "Link signal" in `CONTEXT.md`, and "Probe link" no longer tied to a
  charger; step 4d done in `docs/ROADMAP.md`, its field check in the
  Pending checks, linked to this change; the README's status table: thirteen entities and the event
  stream — verify: `just repository-check` passes

## 6. Checks

- [x] 6.1 `just check` passes — verify: the command exits 0 locally

## Outside this change

- A board updated to the release that brings the six entities, its free memory measured with the
  Bluetooth proxy and the web server on, and a real cook followed on its event stream: a field
  check, not a task, tracked in the Pending checks of `docs/ROADMAP.md`.

## Workflow follow-up

- Archive the change once every task above is done: in the branch before the merge if they all are
  by then.

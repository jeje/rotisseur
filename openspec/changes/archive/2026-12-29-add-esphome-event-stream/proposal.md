# Proposal

## Why

Roadmap stage 4, the gateway: step 4d, the event stream, and the core half of step 4e, the app's
gateway mode. A gateway already follows the cook for Home Assistant from a board that stays near
the charger, but the app can follow it only over Bluetooth, from the phone's own slot on the
charger and within its range. ESPHome's web server streams every entity's state to any client on
the local network, as server-sent events on `/events`, with no broker and no Home Assistant in
between: a phone on the same network could follow the cook from the gateway, out of Bluetooth
range, without taking one of the charger's two slots.

Two things stand in the way. The seven entities are cut for a person reading Home Assistant, not
for a client that must keep the app's behaviour: the remaining time is already smoothed and
rounded, so the app's own countdown cannot run from it; the elapsed cooking time that gives the
time to target, the probe's battery and the two signal strengths, which the app shows, are not
published at all; and nothing says which probe an entity comes from. And the app's probe monitor
takes only Bluetooth frames: values that a gateway decoded have no way in.

The gateway should send raw values, as the probe gave them, and leave each client, Home Assistant
as much as the app, to decide how it shows them. One gateway is also meant to follow several
probes, a Thermomix Sensor and later a ThermoPro TP904 side by side: the contract must tell their
entities apart without renaming them.

This change makes the gateway's entities a contract that the app can read back, for each probe a
gateway follows, and gives the core's probe monitor a second input, a gateway's event stream, so
that the next change only has to wire the app to it.

## What Changes

- The gateway publishes six more entities, thirteen in all, each a raw value:
  - `estimate`, "Estimate": the charger's latest estimate of the remaining time, in seconds, as it
    came, before the smoothing that the remaining time applies; unknown when the charger has none.
    Diagnostic and disabled by default in Home Assistant, since it would show a second remaining
    time next to the one a person reads; the event stream carries it all the same.
  - `elapsed_cooking_time`, "Elapsed cooking time": the time since the cook entered the cooking
    state, in seconds, as the charger counts it; unknown when the charger gives none. A plain
    entity, enabled, a duration whose display unit a person picks in Home Assistant.
  - `probe_battery`, "Probe battery": the probe's battery level, in percent. Diagnostic, enabled.
  - `probe_signal`, "Probe signal": the probe's signal strength as the charger hears it, in dBm,
    published at each change. Diagnostic and disabled by default in Home Assistant, which would
    otherwise record it at each change; the event stream carries it all the same.
  - `link_signal`, "Link signal": the signal strength of the gateway's own connection to the device
    it joins, the charger for the Thermomix Sensor, in dBm, read every 5 seconds while connected, as
    the app reads its own; unknown without a connection. Diagnostic and disabled by default, for the
    same reason. Named after the probe link rather than the charger, so that it holds for other
    probes, such as the TP904, whose unit is no charger.
  - `driver`, "Driver": the key of the driver that follows the probe, such as `thermomix-sensor`,
    published once at start-up. Diagnostic.
- The existing seven entities keep their values: the remaining time stays smoothed, in whole
  minutes, for Home Assistant out of the box.
- The core names each entity: the names that the package, the example and the README give, now
  held in the core, so that a client reading the gateway's entities by name finds the same. The
  component warns at validation when an entity carries another name, or names another device than
  its probe's, and the README says to rename an entity in Home Assistant, which keeps the stream's
  names.
- The C interface carries the six values, and its set of changed entities widens from 8 to 16
  bits. The core says when the board reads the link's signal strength, and takes the reading.
- Each probe of a gateway may take a device of its own, one of the ESPHome sub-devices that the
  configuration declares: all its entities then belong to that device, under the standard names,
  and Home Assistant shows each probe as a device. ESPHome refuses two entities of one device with
  the same name, so several probes with the standard names need one device each but the first. A
  probe without one stays on the gateway's own device, as today.
- The gateway's README documents the event stream: the `web_server` block a device adds, the
  stream's address, what each entity's event carries, that the stream is open to the local network
  unless the block sets a password, and how to rename an entity without breaking a client. Test
  configurations compile the package with a web server, and validate two probes in two devices.
- The core gains a relay: the latest value of each entity that a gateway published, turned back
  into a snapshot, so that the probe's link state, cook progress and cook events run on it as they
  do on frames. A value it cannot read is unknown, never zero. A relay follows one probe: the
  gateway's own device, or the device it is given, whose name the stream puts in each entity's id.
  The core also lists the probes that a stream carries, each with its device and its driver.
- The link follows the gateway's link state and the stream itself: the probe is heard while the
  gateway reads it connected and the stream is alive; the link turns silent when the stream brings
  nothing for 30 seconds, and lost when the gateway loses the probe or the stream closes.
- The probe monitor of the bindings takes a gateway's event stream: when it opens, with the probe's
  device, each event, and when it closes. Its accessors answer the same questions either way. A
  function of the bindings reads, from one event, the probe it names, so that a client lists a
  gateway's probes.
- A link tracker takes its silence threshold explicitly, for a client that is not a driver's
  session.

## Capabilities

### New Capabilities

- `gateway-relay`: what a client of a gateway rebuilds from the entities that the gateway
  publishes: the snapshot, the link and the frame problem, and what it reads as unknown.

### Modified Capabilities

- `gateway-home-assistant`: six new entities, "Estimate entity", "Elapsed cooking time entity",
  "Probe battery entity", "Probe signal entity", "Link signal entity" and "Driver entity"; "Stable
  entity names" now covers thirteen entities, the names the core holds, and renaming in Home
  Assistant.
- `gateway-component`: new requirements, "Event stream" and "Event stream documented", for the
  entities on the web server's stream and its documentation, "One device per probe", for several
  probes under the standard names, and "Entity renamed in the configuration", for the warnings.
- `core-bindings`: new requirements, "Probe monitor fed by a gateway's event stream" and "Probe
  named by a gateway's event".
- `link-state`: a new requirement, "Silence threshold given by the client", for a link tracker that
  no driver sets.

## Out of scope

- The app's gateway mode itself: the event-stream source in Kotlin, the discovery of gateways on
  the local network, choosing between Bluetooth and a gateway, the foreground service, and what the
  cook screen shows of a gateway, its signal included (`add-android-gateway-mode`, the next change).
- MQTT, for the gateway and for the app (`add-esphome-mqtt`).
- Who notifies during a cook followed in gateway mode, the app or Home Assistant: a product
  question for the next change.
- Showing the raw values as the app does in Home Assistant, such as a smoothed countdown run by the
  core: a Home Assistant integration is a product question, not this change.
- The core temperature at the start of the cook: no entity carries it, and the relay takes the
  latest core temperature when the cook starts.
- Several probes over MQTT: ESPHome builds an entity's topic from its name, not its device, so two
  probes with the standard names would share topics (`add-esphome-mqtt` settles it).
- Turning on the web server in the package: a device adds its own `web_server` block, since it
  opens a port to the local network.
- The ThermoPro TP904 platform on the gateway, roadmap stage 5: its driver key is what the Driver
  entity will tell apart.
- Updating a board, measuring its free memory, and the real cook that checks the stream: a field
  check, in the Pending checks of `docs/ROADMAP.md`.

## Impact

- `core/rotisseur/src/gateway.rs`: the six entities, their names, `Changed` on 16 bits, the
  driver given to the publisher, and when to read the link's signal strength.
- `core/rotisseur/src/relay.rs`, new: the relay and the probe listing, in `rotisseur-core`,
  `no_std`.
- `core/domain/src/link.rs`: `LinkTracker::with_silent_after`.
- `core/c/src/lib.rs` and the generated `esphome/components/rotisseur/rotisseur.h`: the six values,
  `changed` on 16 bits, six new `ROTISSEUR_CHANGED_*` constants, and two functions for the link's
  signal strength.
- `core/uniffi/src/monitor.rs`: three new methods on `ProbeMonitor`, `on_event_stream_opened`,
  `on_event_stream_event` and `on_event_stream_closed`, and a function, `event_stream_probe`;
  `serde_json` becomes a runtime dependency of `rotisseur-uniffi`. The existing methods keep their
  signatures.
- `esphome/components/rotisseur/`: the six sensors, the reading of the link's signal strength,
  the probe's device and the name warning in `__init__.py`, `thermomix_sensor.h` and `.cpp`.
- `esphome/rotisseur.yaml`, `esphome/example.yaml`, `esphome/tests/`, `esphome/README.md`.
- `README.md` and `docs/ROADMAP.md`: step 4d, and the gateway's thirteen entities.
- `CONTEXT.md`: the relay, and the link signal; the probe link, no longer tied to a charger.
- Releases: the next `esphome-N` tag carries the new interface; a device on an older tag keeps its
  seven entities, and a client lists none of its probes, since it publishes no driver.
- Open pull request #30, the ThermoPro TP904 driver, adds a link state, `login_refused`: whichever
  merges second adds it to the names the relay reads.

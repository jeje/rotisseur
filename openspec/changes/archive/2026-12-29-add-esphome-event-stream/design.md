# Design

## Context

A gateway already runs the core's rules on its board: it decodes frames, follows the link and the
cook progress, and publishes seven entities that changed (`core/rotisseur/src/gateway.rs`,
`Publisher`). ESPHome's web server, once a device adds it, sends every entity's state as
server-sent events on `/events`: an event `state` whose data is a JSON object with the entity's
`id`, `{domain}/{name}`, or `{domain}/{device}/{name}` for an entity of an ESPHome sub-device, its
`value` (a number, `null` when it is not a number, or the text) and its `state` (the text shown,
`NA` for a number that is not one), the states of all entities when a client connects, an event
`ping` every 10 s, and `log` events. The stream names an entity by the name its configuration gives
it, and carries no device class nor unit.

The app's probe monitor (`core/uniffi/src/monitor.rs`) takes frames only, and runs the snapshot, the
link tracker, the cook progress, the cook events and the frame problems on them. The proposal
explains why the app needs a second input; the specs say what it must give.

## Goals / Non-Goals

**Goals:**

- Raw values on the wire: the gateway publishes what the probe gave, and each client, Home
  Assistant as much as the app, decides how to show it.
- One place, the core, that knows how the gateway's entities map back to a snapshot, so that the
  Android app, the Mac app and any later client follow a gateway with the same rules.
- The relay in `no_std`, next to the gateway that publishes what it reads, so that both halves of
  the contract are tested together on the recorded cook.
- No change to the frames' path through the probe monitor, nor to its existing signatures.

**Non-Goals:**

- Reading the stream over the network: the client opens it, the core takes its events.
- Showing the raw values in Home Assistant as the app shows them: the existing seven entities keep
  doing that for a person, and an integration that runs the core is another question.

## Decisions

### Six raw entities, the seven kept

The remaining-time entity is what the app shows, smoothed and rounded to the minute: fed back into
the cook progress, it would be smoothed twice, and a precise countdown cannot be rebuilt from whole
minutes. The gateway adds the values the app runs on, each as the driver decoded it:

| Entity | Value | Published | Home Assistant |
| --- | --- | --- | --- |
| Estimate | remaining time, seconds | when it changes, about every 32 s on the recorded cook | duration, diagnostic, disabled by default |
| Elapsed cooking time | seconds | when it changes, about every second while cooking | duration, enabled |
| Probe battery | percent | when it changes | battery, diagnostic, enabled |
| Probe signal | dBm | when it changes, most status frames | signal strength, diagnostic, disabled by default |
| Link signal | dBm | read every 5 s while connected, when it changes | signal strength, diagnostic, disabled by default |
| Driver | driver key, `thermomix-sensor` | once, at the first publication | diagnostic |

The seven keep their values, so that a person reading Home Assistant sees the same cook as before.
Three entities are disabled by default because they would mislead or weigh on Home Assistant, never
because the stream lacks them: disabling an entity touches Home Assistant's registry only, and the
web server streams it all the same, adding an `is_disabled_by_default` field to its description.
The estimate would show a second remaining time next to the smoothed one, in another unit. The
probe signal changes at most status frames, 1907 times over the recorded cook's 45 minutes, which
Home Assistant would record each time; the link signal may change at each reading, every 5 s.

The elapsed cooking time is enabled: it duplicates nothing and tells a person how long the meat has
cooked. Home Assistant converts a duration's unit for display, so the gateway publishes seconds and
a person picks minutes or hours. It writes to Home Assistant's history every second while cooking;
the README shows how to leave it out of the recorder. No state class: its long-term statistics
would mean nothing.

Alternatives considered: the elapsed time in whole minutes, the relay adding the seconds since the
minute arrived; rejected, since the gateway would round a value for one client and the relay would
undo it. Throttling the signal; rejected, a second rule to keep in step with the relay.

### Two signals, both named after what they measure

The app shows two signal strengths: the probe's, as the charger hears it, which the status frames
carry, and its own link's, which it reads from its Bluetooth connection every 5 s. A gateway holds
the same two: the probe signal comes from the snapshot; the link signal is the gateway's own
connection to the device it joins. The core says when it is due, `Gateway::signal_due`, every
`SIGNAL_INTERVAL_MILLIS` (5 s) while a connection is open, and takes the reading,
`Gateway::on_signal`, through `signal::measured_rssi`, so that 127 or a value out of range reads
unknown as it does in the app. The board asks the Bluetooth stack with `esp_ble_gap_read_rssi` and
passes on the result that its GAP event handler receives for its own peer. The link signal turns
unknown when the connection closes, and a reading that arrives after it is dropped.

The entity is named after the probe link, not the charger: a gateway that follows a TP904 joins its
unit, which is no charger, and a probe that a later driver joins directly has none. A client in
gateway mode reads it where it would read its own link's signal.

Alternative considered: "Charger signal", then "Base signal"; rejected, since neither holds for a
TP904 nor for a probe joined directly.

### Names held by the core, renames in Home Assistant

`Entity::name` gives each entity's name, and `Entity::from_name` reads it back; the package, the
example and the README give the same names, which `scripts/check-esphome-entities.py` already
checks against the README, and a core test checks against the README as well. The state names
(`cook_state_name`, `link_state_name`, `incomplete_data_name`) gain their reverse functions next to
them, with round-trip tests over every value.

The stream identifies an entity by its configured name and nothing else: no device class, unit nor
key. Renaming an entity in Home Assistant's interface changes its registry entry only, so the
stream keeps the standard name and a client keeps reading it; renaming it in the configuration
changes its id in the stream. The README says to rename in Home Assistant, and the component warns
at validation when a probe's entity carries a name other than its standard one, or names another
device than its probe's. A client that finds no probe says so (the next change).

Alternative considered: reading an entity by another field; rejected, since the stream carries
none that the configuration does not also set.

### Several probes: one ESPHome device each

ESPHome lets a configuration declare sub-devices (`esphome: devices:`) and attach any entity to one
with `device_id`. Home Assistant shows each sub-device as a device of its own, and the stream names
it in the entity's id. ESPHome refuses two entities of one device with the same name, so two
probes under the standard names need two devices: the gateway's own and one sub-device, or one
sub-device each.

The component takes a `device_id` on the probe, and a validator gives it to each of the probe's
entities that names none, before ESPHome validates them, so that a probe moves to its device in
one line. An entity that names another device keeps it, with a warning, since the relay looks for
it on the probe's device. A probe without one stays on the gateway's own device, and a device that
follows one probe keeps its entities' ids in Home Assistant.

The relay is built with the probe's device, none for the gateway's own, and reads an entity only
when its id is exactly `{domain}/{name}` or `{domain}/{device}/{name}`: it compares slices, with no
allocation, in `no_std`. The other devices' events change none of its values but still say that the
stream is alive.

Alternatives considered: names prefixed per probe, such as "TP904 core temperature"; rejected,
since a client would have to know each prefix, which the person writing the configuration chooses.
One gateway per probe; rejected, since a board has connection slots for more than one probe and
roadmap stage 5 checks that one gateway follows both.

### The Driver entity lists the probes

Each probe publishes its driver's key, as the `driver` text sensor, at its first publication. A
client lists a gateway's probes from the Driver events among the states sent when it connects: each
gives the probe's device and the driver whose rules apply to it, such as the Thermomix Sensor's or,
from stage 5, the TP904's. A gateway on a release before this change publishes no Driver, and a
client lists none of its probes.

Alternative considered: listing by the link-state entity and assuming the Thermomix Sensor;
rejected, since stage 5 brings a second driver to the same gateway, and pull request #30 reaches the
TP904's driver before then.

### The relay in `rotisseur-core`, the JSON in the bindings

`core/rotisseur/src/relay.rs` takes typed inputs, an entity and its value, a number or a text, plus
"something arrived" for any other event, and holds the latest value of each entity. It reads the
elapsed time, the battery and the two signals as published, and ignores the Driver, which the
listing reads. JSON parsing stays in `rotisseur-uniffi`, with `serde_json`, which the workspace
already locks for tests: the board never reads JSON, and `rotisseur-core` stays free of it. An
event whose data is not an entity's state is only "something arrived".

### Heard is a stream event while the gateway hears the probe

The relay's channels are measured by the probe and stamped with the time the probe was last heard,
so that the link tracker's rule, heard means a channel measured by the probe received again, holds
as is. The probe is heard at each event, a ping included, while the gateway's link state reads
connected; the gateway already drops a silent connection after the driver's 10 s, so a ping
received while it reads connected says that the gateway heard the probe within 10 s.

The tracker's silence threshold is 30 s, three missed pings: the client then knows that the stream
itself stopped, before the network gives up on it. When the gateway reads silent, the relay reads
silent at once, since the probe was last heard. The tracker gets this threshold through a new
`LinkTracker::with_silent_after`, which the relay alone uses.

```mermaid
flowchart LR
  A[Stream opens] --> B{Gateway link state}
  B -- connected --> C[Each event: probe heard]
  B -- silent --> D[Silent since last heard]
  B -- docked --> E[Docked]
  B -- lost or waiting --> F[Lost]
  C -- no event for 30 s --> D
  C -- stream closes --> F
  E -- stream closes --> E
```

The stream's opening opens a connection in the tracker only once the gateway reads connected or
docked; a stream that closes ends it as docked if the gateway last read docked, as lost otherwise.

### Start and peak core

Cook events take the start core from the first core reading received after the cook starts. The
relay stamps the core channel with the time the probe was last heard, so the start core is the
latest core temperature when the cook state turns cooking: the same reading, unless the probe sent
a new one in between, within a fraction of a degree on the recorded cook. The round-trip test
checks it with the tolerance the specs give the temperatures, or reports the difference.

### Three new methods on the probe monitor

`on_event_stream_opened(device, at_millis)`, `on_event_stream_event(event, data, at_millis)` and
`on_event_stream_closed(at_millis)`. The first one creates the relay for the probe's device, `null`
for the gateway's own, and gives the monitor the 30 s tracker; the accessors read the same fields
as for frames, so the app's screen and service need no second path. `on_event_stream_event`
returns the cook events raised, as `on_frame` does, and never an error: an event it cannot read
changes nothing. `frame_problem` gives the relay's problem in this mode, with the count of
rejections that raises one, since the stream does not carry the count.

Alternative considered: a second monitor type for a gateway. Rejected: the service and the screen
would need two paths for the same accessors.

A free function, `event_stream_probe(event, data)`, gives the probe that a Driver event names, as a
record holding its device, `null` for the gateway's own, and its driver's key; any other event, or
a key no driver of the core has, gives none.

### `changed` on 16 bits

Thirteen entities need thirteen bits: `Changed` and the C `changed` field go from `u8` to `u16`.

### A larger gateway storage

The gateway keeps the entities it last published, and they grow by five numbers and the driver's
key, while the gateway also keeps the link signal and when it last asked for it: on a 64-bit host
it reaches 792 bytes, past the 768 of `ROTISSEUR_GATEWAY_SIZE`. The storage grows to 224 words,
896 bytes, which leaves about a hundred bytes for the next fields; a board spends 128 more bytes
of static memory. The const assertion that checks the fit on every target stays, and the header
is generated again, so the firmware's `static_assert` follows.

## Risks / Trade-offs

- [An older gateway publishes none of the six] → a client lists none of its probes; the README
  says which `esphome-N` release brings them.
- [The elapsed cooking time fills Home Assistant's history, one state a second] → the README shows
  the recorder's `exclude`; the two signals, as frequent, are disabled by default.
- [The cook-ended alert arrives up to one ping late] → the stream sends the cook state when it
  changes, not with the ping; only a gateway that loses its network delays it, and the link then
  turns silent.
- [The stream is open to the local network] → the package never turns the web server on; the
  README shows the block with `auth` and says what it exposes. The next change decides how the app
  passes credentials.
- [A first estimate after the stream opens may be up to 32 s old] → the cook progress starts
  approximate, as on frames after a reconnection, and settles on the next estimate.
- [ESPHome changes the event's format] → the parser reads `id`, `value` and `state` only, tolerates
  any other field, and the round-trip test fixes the format the package's ESPHome version sends.
- [An entity or a probe's device is renamed in the configuration] → its id changes in the stream;
  the component warns for an entity, and the client lists the probes again for a device.
- [MQTT names an entity's topic after its name, not its device] → two probes under the standard
  names would share topics; `add-esphome-mqtt` settles how its topics tell probes apart.
- [Pull request #30 adds a link state, `login_refused`] → whichever merges second adds its name to
  `link_state_from_name`, which a round-trip test over every link state catches.

## Migration Plan

Nothing to migrate: a device keeps its seven entities until it updates to the release that brings
the six new ones. The elapsed cooking time, the probe battery and the driver then appear in Home
Assistant; the estimate and the two signals appear disabled. The app gains no behaviour until the
next change wires the stream.

# Rotisseur gateway for ESPHome

An ESPHome component that monitors a Thermomix® Sensor from an ESP32 and shows its cook in Home
Assistant, through ESPHome's native API. The board can run ESPHome's Bluetooth proxy at the same
time. The component only reads the probe and never bonds; the Thermomix keeps driving the cook.

The component is a thin binding: the decoding, the link rules and the cook progress come from
Rotisseur's Rust core, the one the Android app links, prebuilt for each supported chip
([decision 0002](../docs/decisions/0002-core-technology.md),
[decision 0004](../docs/decisions/0004-core-bindings.md)).

## Requirements

- An ESPHome device of your own, with the ESP-IDF framework, already adopted in Home Assistant,
  on one of the chips below.
- ESPHome 2026.12.0 or later; tested with 2026.12.0 and 2026.12.2.

| Chip | Core build (Rust target) | Board the checks compile for |
| --- | --- | --- |
| ESP32 | `xtensa-esp32-none-elf` | M5Stack Atom Lite (`m5stack-atom`), the reference board |
| ESP32-S3 | `xtensa-esp32s3-none-elf` | `esp32-s3-devkitc-1` |
| ESP32-C3 | `riscv32imc-unknown-none-elf` | `esp32-c3-devkitm-1` |
| ESP32-C6 | `riscv32imc-unknown-none-elf` | `esp32-c6-devkitc-1` |

The C6 adds atomics to the C3's instruction set, which the core does not use: one RISC-V build
serves both. Other chips are refused when the configuration is checked: the ESP32-S2 has no
Bluetooth, and the C2 is left out for now. Only the classic ESP32 has run the gateway on a board
so far; the others compile, link the core and pass the same checks.

## Importing the package

The gateway is not a device of its own: it adds to an ESPHome device you already run, such as a
Bluetooth proxy, which keeps doing what it did. [`rotisseur.yaml`](rotisseur.yaml) is a package
that the device's configuration imports from a release tag of this public repository,
`esphome-<number>`: the tag carries the package, the component and the core built for each chip,
so the device needs no fork, no clone, no token and no Rust toolchain. ESPHome then compiles the
device's firmware, as it does for any change to its configuration.
[Releases](https://github.com/jeje/rotisseur/releases) list the tags; take the highest number.

```yaml
substitutions:
  rotisseur_mac_address: !secret probe_mac # optional with one probe

packages:
  rotisseur:
    url: https://github.com/jeje/rotisseur
    ref: esphome-<number>
    files: [esphome/rotisseur.yaml]
```

Add these blocks to the device's configuration and install it as usual, over the air. The device
keeps its own name, board, `wifi:`, `api:`, `ota:` and `logger:`: Rotisseur adds no credential and
changes none. A key the device already sets, such as `esp32_ble`, merges with the package's, and
the device's value wins.

`main` and branches carry no build: a device that imports them is refused when its configuration
is checked, with the missing build named. To update, change `ref:` to the new tag; the package
then takes the component from that same tag.

### Settings

The package reads three substitutions, which the device sets in its own `substitutions:`. ESPHome
does not read secrets inside a remote package, so a secret goes through a substitution.

| Substitution | Default | Sets |
| --- | --- | --- |
| `rotisseur_mac_address` | empty | The probe's address, from the device's `secrets.yaml`. Empty, the gateway monitors the first charger it hears |
| `rotisseur_dump_frames` | `false` | `true` logs each frame the probe sends ([Frame log](#frame-log)) |
| `rotisseur_component_source` | the package's own tag | Where the component comes from; only a [private copy](#from-a-private-copy) sets it |

The package monitors one probe and takes 4 Bluetooth connections, the probe's and the three slots
of a Bluetooth proxy at its default size ([Connection budget](#connection-budget)). A device whose
proxy has more slots sets its own `esp32_ble: max_connections`, which wins. A device that needs
several probes, or other entity names, uses the blocks of [From a clone](#from-a-clone) instead.

### From a private copy

Optional: the import above needs none of this. A copy of this repository kept in a private
repository, with release tags of its own that carry the builds, needs a token for both fetches:
the package's, and the component's, which the package makes from `rotisseur_component_source`. A
fine-grained personal access token with read access to the copy's contents is enough; `username`
is the GitHub account that owns the token. To change the code, work [from a clone](#from-a-clone)
instead: the release workflow makes tags that carry the builds in this repository only.

```yaml
substitutions:
  rotisseur_mac_address: !secret probe_mac
  rotisseur_component_source:
    type: git
    url: https://github.com/<owner>/rotisseur # the private copy
    ref: esphome-<number> # the package's tag
    username: !secret github_username
    password: !secret github_token

packages:
  rotisseur:
    url: https://github.com/<owner>/rotisseur
    ref: esphome-<number>
    username: !secret github_username
    password: !secret github_token
    files: [esphome/rotisseur.yaml]
```

The tag then appears twice: an update changes both.

## From a clone

A device can also take the component from a checkout of this repository, with the tools from
`just setup`: to follow several probes, choose the entities, or try a branch.
[`example.yaml`](example.yaml) is the list of blocks to add to that device's configuration, not a
configuration on its own.

1. `just esphome-build` builds the core for each chip into `esphome/components/rotisseur/lib/`,
   ignored by git. The first run installs Espressif's Rust toolchain through espup.
2. Add the example's blocks to the device's configuration, and `min_version: 2026.12.0` under its
   `esphome:`. Point `path:` under `external_components` at this checkout's `esphome/components`.
3. Install the configuration on the device as usual, over the air.

Rebuild the core after each update of the checkout.

### Blocks the device may already have

ESPHome refuses a key given twice, so a block the device already has is merged into it, never
added again. The example marks them MERGE:

| Block | What to merge |
| --- | --- |
| `esp32_ble` | `max_connections`, sized as in [Connection budget](#connection-budget) |
| `esp32_ble_tracker` | Nothing, unless its `scan_parameters` set a `window` close to the `interval`, as presence sensing often does: then add `connection_scan_window: 30ms`, so that the scan leaves the radio to the probe's connection |
| `bluetooth_proxy` | Nothing: the proxy keeps its settings. A device without a proxy leaves this block out |
| `debug`, `sensor` | `debug:` once, and the `debug` platform as one more item of the `sensor:` list |

A block that the device pulls in through `<<: !include` is replaced whole by a block of the same
name written in the device's file: copy the included content into the merged block.

## Configuration

```yaml
rotisseur:
  thermomix_sensor:
    - id: thermomix_sensor
      mac_address: !secret probe_mac # optional with one probe
      core_temperature:
        name: Core temperature
```

With one probe, `mac_address` is optional: without it, the gateway monitors the first charger it
hears; with it, only that one. With several probes, each needs a `mac_address`, all different;
ESPHome refuses the configuration otherwise. `dump_frames: true` logs each frame the probe sends
([Frame log](#frame-log)); it is off by default. Each entity is optional and takes ESPHome's usual
sensor options.

### Several probes

Each probe goes on its own sub-device, so that its entities keep their standard names and Home
Assistant shows one device per probe. `device_id` on the probe applies to all its entities; an
entity can still name another sub-device of its own, but the [event stream](#event-stream)'s
clients then miss it, since they look for a probe's entities on its Driver's device:

```yaml
esphome:
  devices:
    - id: thermomix_probe
      name: Thermomix probe
      relation: via
    - id: second_probe
      name: Second probe
      relation: via

rotisseur:
  thermomix_sensor:
    - id: thermomix_sensor
      mac_address: !secret probe_mac
      device_id: thermomix_probe
      core_temperature:
        name: Core temperature
    - id: second_thermomix_sensor
      mac_address: !secret second_probe_mac
      device_id: second_probe
      core_temperature:
        name: Core temperature
```

Without sub-devices, two probes cannot both name an entity `Core temperature`: ESPHome refuses the
configuration. Each probe also takes one connection of the budget
([Connection budget](#connection-budget)).

An entity keeps the name in the table below, which the [event stream](#event-stream) and its
clients look for. To show another name, rename the entity in Home Assistant: ESPHome warns when
the configuration names an entity otherwise, or puts it on another device than its probe.

## Entities

Names below are the package's and the example's. Home Assistant prefixes each identifier with
the device's own name: `<device>` stands for it, `my_proxy` for a device named `My proxy`. For a
probe on a sub-device, `<device>` stands for the sub-device's name instead, as
`thermomix_probe` for `Thermomix probe`. Dashboards and automations can rely on them across
updates.

| Key | Name | Home Assistant entity | Reads |
| --- | --- | --- | --- |
| `core_temperature` | Core temperature | `sensor.<device>_core_temperature` | °C, at the probe's tip |
| `ambient_temperature` | Ambient temperature | `sensor.<device>_ambient_temperature` | °C, at the probe's ceramic end: not the oven's temperature |
| `target_temperature` | Target temperature | `sensor.<device>_target_temperature` | °C, the target set on the Thermomix |
| `remaining_time` | Remaining time | `sensor.<device>_remaining_time` | Minutes, whole, rounded up |
| `cook_state` | Cook state | `sensor.<device>_cook_state` | `idle`, `target_set`, `cooking`, `target_reached`, `resting`, `ended`, `unrecognized` |
| `link_state` | Link state | `sensor.<device>_link_state` | `waiting`, `connected`, `silent`, `lost`, `docked` (diagnostic) |
| `incomplete_data` | Incomplete data | `sensor.<device>_incomplete_data` | `none`, or a frame problem's code and content, as `F1 · status` (diagnostic) |
| `estimate` | Estimate | `sensor.<device>_estimate` | Seconds, the probe's own estimate before the remaining time's smoothing and rounding (diagnostic, disabled by default) |
| `elapsed_cooking_time` | Elapsed cooking time | `sensor.<device>_elapsed_cooking_time` | Seconds since the cook started |
| `probe_battery` | Probe battery | `sensor.<device>_probe_battery` | %, the probe's battery (diagnostic) |
| `probe_signal` | Probe signal | `sensor.<device>_probe_signal` | dBm, the probe's signal as the device it joins hears it: the charger, for a Thermomix Sensor (diagnostic, disabled by default) |
| `link_signal` | Link signal | `sensor.<device>_link_signal` | dBm, the gateway's own link to that device, read every 5 s while connected (diagnostic, disabled by default) |
| `driver` | Driver | `sensor.<device>_driver` | The key of the driver that follows the probe, as `thermomix-sensor` (diagnostic) |

A value the core does not have reads unknown, never zero: no temperature before the first
reading, no target before one is set. The remaining time reads 0 once the target is reached, and
unknown while there is no cook or no estimate yet.

An entity disabled by default stays out of Home Assistant's dashboards and history until it is
enabled there; the gateway still measures it. The estimate would show a second remaining time,
and the two signals change every few seconds.

The link state tells a finished cook from a failure: `docked` when the probe is back in its
charger, `lost` when it went out of reach mid-cook, `waiting` before the gateway has ever been
connected.

Incomplete data reads `none` until frames of one content keep being dropped: three in a row of the
probe's temperatures, cook status, cook setup or battery. It then reads the problem's code and that
content, as `F1 · status` for status frames that arrive cut short, until a frame of that content
arrives whole; a reconnection does not clear it. [`docs/PROBLEM-CODES.md`](../docs/PROBLEM-CODES.md)
lists the codes, the same the app shows.

## Event stream

A client on the local network, such as the app, can follow the cook without Home Assistant,
through ESPHome's web server. The package does not turn it on, since it opens a port to the local
network: the device adds the block itself.

```yaml
web_server:
  auth:
    username: rotisseur
    password: !secret web_server_password
    type: digest
```

Without `auth`, anyone on the local network reads the stream, and the device's web page too. With
it, every request asks for the password, the stream's included. Keep `type: digest`: with basic
authentication, the password would cross the network in clear, and the app refuses to send it.

The stream is `http://<device address>/events`, as server-sent events. When a client connects, a
`ping` event carries the device's description, then a `state` event per entity gives its current
value and its description: its `name`, its `uom`, its `entity_category`, its `device` for a probe on
a sub-device, and `is_disabled_by_default` when it is disabled by default. Then a `state` event
follows each value the gateway publishes, a `ping` every 10 s, and a `log` event each line of the
device's log.

```text
event: state
data: {"id":"sensor/Core temperature","value":54.53,"state":"54.5 °C"}

event: state
data: {"id":"text_sensor/Cook state","value":"cooking","state":"cooking"}
```

`id` names the entity: its kind, then its name, with the sub-device's name between them for a probe
on a sub-device, as `sensor/Thermomix probe/Core temperature` in
[Several probes](#several-probes). For a number, `value` is the raw value, and `state` the value as
displayed, rounded, with its unit; an unknown number reads `"value":null,"state":"NA"`. For a text,
`value` and `state` are the same, and the cook state reads `unknown` while there is none.

| Name | Event id | Value |
| --- | --- | --- |
| Core temperature | `sensor/Core temperature` | °C |
| Ambient temperature | `sensor/Ambient temperature` | °C |
| Target temperature | `sensor/Target temperature` | °C |
| Remaining time | `sensor/Remaining time` | Minutes |
| Cook state | `text_sensor/Cook state` | A cook state, or `unknown` |
| Link state | `text_sensor/Link state` | A link state |
| Incomplete data | `text_sensor/Incomplete data` | `none`, or a problem's code and content |
| Estimate | `sensor/Estimate` | Seconds |
| Elapsed cooking time | `sensor/Elapsed cooking time` | Seconds |
| Probe battery | `sensor/Probe battery` | % |
| Probe signal | `sensor/Probe signal` | dBm |
| Link signal | `sensor/Link signal` | dBm |
| Driver | `text_sensor/Driver` | A driver's key |

A client finds each entity by its standard name, the one in the table. An entity renamed in the
configuration leaves the stream under its new name, and ESPHome warns about it when it validates
the configuration: rename it in Home Assistant instead, which keeps the stream's name. An entity
disabled by default in Home Assistant is still in the stream.

The six entities from the estimate on come with the first release after `esphome-3`: a device on a
tag up to `esphome-3` publishes the first seven only, without the Driver, and a client lists none
of its probes.

The elapsed cooking time changes every second while a cook runs. To keep it out of Home
Assistant's history, exclude it from the recorder in Home Assistant's own configuration:

```yaml
recorder:
  exclude:
    entities:
      - sensor.<device>_elapsed_cooking_time
```

### Following from the app

The Android app is a client of this stream. In the app, **Follow through a gateway** lists the
ESPHome devices of the local network, or takes an address typed by hand, asks for the user name and
password above, and shows the probes the gateway follows. Several phones can follow the same cook.
The phone must be on the gateway's local network: the app connects to no other address.

The app decodes nothing: it shows the values above, and raises its own alerts from them. Renamed
entities and a tag up to `esphome-3` leave it without a probe to show.

### One alert, not two

The app alerts when the target is reached, the probe is lost or the cook ends. An automation in
Home Assistant on the same entities alerts a second time. Either leave the alerts to the app, with
no such automation, or have the automation skip its own while the phone follows the cook. Home
Assistant does not know what the app follows, but the app follows only from the home network: an
alert kept for when the phone's owner is away does not double the app's.

```yaml
alias: "Target reached, nobody to hear the phone"
triggers:
  - trigger: state
    entity_id: sensor.<device>_cook_state
    to: "target_reached"
conditions:
  - condition: state
    entity_id: person.<name>
    state: "not_home"
actions:
  - action: notify.notify
    data:
      message: "The core reached its target."
```

## Connection budget

The board has one budget of Bluetooth connections, `esp32_ble.max_connections`, shared by the
proxy's slots and the probes: each `thermomix_sensor` takes one. The package and the example set
4: the proxy's three default slots and one for the probe. ESPHome checks the sum when it compiles,
and takes at most 9 on every supported chip. A device without a proxy sets one per probe.

## The charger's two clients

The Thermomix Sensor's charger serves two Bluetooth clients at once, and the Thermomix takes one.
With a Thermomix, a phone running the app and the gateway, one of the three waits: the gateway
keeps trying on each advertising packet, and its link state reads `waiting` until it gets in.

## Frame log

The gateway can log each frame it receives from the probe, to study the protocol during a cook.
The log is off by default. The package turns it on with a substitution:

```yaml
substitutions:
  rotisseur_dump_frames: true
```

From a clone, the probe turns it on with `dump_frames: true` in its `thermomix_sensor` item. The
probe's lines at startup then show `Dump frames: YES`.

Each line gives the characteristic by the first 8 digits of its UUID, as
[`docs/PROTOCOL.md`](../docs/PROTOCOL.md) names it, the length, and the bytes in hex:

```text
[D][rotisseur:177]: Frame from eebdfbf7, 31 bytes: 00:00:80:02:8C:02:…
```

That is about three lines every two seconds while the probe is connected. They are logged at the
logger's default level, `DEBUG`: a device whose `logger:` sets a higher level, for itself or for
`rotisseur`, shows none. `esphome logs` with the device's configuration reads them over the native
API, even with the serial port off.

## Memory

The example adds the `debug` component's heap sensors, to watch the free memory before and
during a cook, on a board that keeps running everything it ran before.

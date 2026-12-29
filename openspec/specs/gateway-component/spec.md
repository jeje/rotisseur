# gateway-component Specification

## Purpose

Reads supported probes from an ESP32 running ESPHome, read-only, and keeps the link through a
whole cook, next to other Bluetooth uses of the same board.

## Requirements

### Requirement: Same values as the app

The gateway SHALL take its values, link state and cook progress from the shared core, the one
the app links, so that a cook reads the same on both and the gateway decodes nothing of its own.

#### Scenario: Fixture suite through the gateway

- **GIVEN** each recorded frame file under the probe fixtures, replayed on the test clock
- **WHEN** it is fed through the gateway's interface to the core
- **THEN** the values, link state and cook progress read at each step are those the core gives
  for the same file

### Requirement: Monitors the claimed device from passive scans

The gateway SHALL hand each advertising packet the board receives to the core and monitor the
device a driver claims, without needing a scan response, so that it works next to Bluetooth
proxies scanning passively. It SHALL monitor one device per probe platform.

#### Scenario: Advertising packet alone

- **GIVEN** the recorded advertising packet of a supported probe, without its scan response
- **WHEN** it reaches the gateway
- **THEN** the gateway connects to that device with the driver that claims it

#### Scenario: Unrelated devices

- **GIVEN** the synthetic advertisement of a device no driver supports
- **WHEN** it reaches the gateway
- **THEN** the gateway does not connect

#### Scenario: First claimed device kept

- **GIVEN** a gateway monitoring the device at a first synthetic address
- **WHEN** the recorded advertising packet of the same probe type arrives from a second
  synthetic address
- **THEN** the gateway keeps monitoring the first device

### Requirement: Configured address

When the configuration names a device address, the gateway SHALL monitor only that device. One
probe MAY go without an address; with several probes, the configuration SHALL name an address for
each, all different, and SHALL be refused otherwise. An empty address SHALL count as no address.

#### Scenario: Two chargers in reach

- **GIVEN** a configuration naming one synthetic device address, and the recorded advertising
  packet of a supported probe received from that address and from a second synthetic address
- **WHEN** both packets reach the gateway, the second one first
- **THEN** it monitors only the device at the configured address

#### Scenario: Several probes

- **GIVEN** a device configuration with two probes
- **WHEN** it is validated with an address for each, with one address missing, and with the same
  address twice
- **THEN** the first is accepted, and the other two are refused with an error that names
  `mac_address`

#### Scenario: Empty address

- **GIVEN** a device configuration whose probe has an empty address
- **WHEN** it is validated alone, and next to a second probe with an address
- **THEN** the first is accepted with no configured address, and the second is refused with an
  error that names `mac_address`

### Requirement: Read-only link

The gateway SHALL only read characteristics and subscribe to notifications, through the
connection steps the driver declares, and SHALL never bond, so that the Thermomix keeps driving
the cook.

#### Scenario: Connection audit

- **WHEN** the test lists every operation the gateway issues to a Thermomix Sensor charger
- **THEN** it finds only reads and notification subscriptions, and no bonding request

### Requirement: Link kept open

While its device is in reach, the gateway SHALL keep a connection to it: after a connection ends,
for any reason, or an attempt fails, it SHALL connect again on the device's next advertising
packet.

#### Scenario: Connection lost mid-cook

- **GIVEN** a gateway whose connection to its device ends without the probe reported docked
- **WHEN** the device's next advertising packet arrives
- **THEN** the gateway connects again, with the link state kept across both connections

#### Scenario: Charger already serving two clients

- **GIVEN** a gateway that has never heard the probe, and a charger that refuses its connection
- **WHEN** the device keeps advertising
- **THEN** the gateway tries again on each advertising packet, and the link state stays waiting

### Requirement: Silent connection dropped

When the link state turns silent on an open connection, the gateway SHALL drop that connection,
so that a half-open link through a busy radio does not hold the gateway for the rest of the cook.

#### Scenario: Half-open link

- **GIVEN** an open connection on which new readings last arrived at time T, on the test clock
- **WHEN** the clock reaches T plus the driver's silence threshold without new readings
- **THEN** the gateway drops the connection, and connects again on the device's next advertising
  packet

### Requirement: Coexistence with a Bluetooth proxy

The gateway SHALL run on a board that also runs the ESPHome Bluetooth proxy, each probe platform
taking one connection from the board's shared budget, which the component's README gives.

#### Scenario: Proxy and probe on one board

- **GIVEN** the gateway added to an existing device, with the Bluetooth proxy enabled
- **WHEN** it is compiled for a board of each supported chip, the M5Stack Atom Lite among them
- **THEN** each build succeeds, and the board's connection budget holds every proxy slot and one
  connection for the probe

### Requirement: No secrets in the repository

The example SHALL hold no credential: the device its blocks are added to keeps its own, from its
local `secrets.yaml`, which stays outside the repository. Its checks SHALL use placeholder values
only.

#### Scenario: Example audit

- **WHEN** the hygiene and secret scans run on `esphome/`
- **THEN** they find no credential, and no `secrets.yaml` is committed

### Requirement: Supported chips

The gateway SHALL run, with the ESP-IDF framework, on the classic ESP32, the ESP32-S3, the
ESP32-C3 and the ESP32-C6, and SHALL refuse any other chip when the configuration is validated,
with an error that names the chips it supports.

#### Scenario: Each supported chip

- **GIVEN** the gateway added to an existing device
- **WHEN** it is compiled for a board of each supported chip
- **THEN** each build succeeds

#### Scenario: Chip without a build

- **GIVEN** a device configuration for a Bluetooth chip the gateway does not support, such as the
  ESP32-C2
- **WHEN** it is validated
- **THEN** it is refused with an error that names the supported chips

### Requirement: Frame log

When a probe's configuration turns `dump_frames` on, which is off by default, the gateway SHALL
write one `DEBUG` line into the device's log for each frame it receives from that probe, before
the core decodes it: the first 8 hexadecimal digits of the characteristic's UUID, as
`docs/PROTOCOL.md` names it, the frame's length, and its bytes in hexadecimal. The line SHALL
carry no device address and no identifier.

#### Scenario: No frame line by default

- **GIVEN** a probe whose configuration does not set `dump_frames`, on a device at the logger's
  default level, `DEBUG`
- **WHEN** the probe sends frames
- **THEN** the log shows no frame line
- **AND** the probe's configuration lines show `Dump frames: NO`

#### Scenario: Turned on from the package

- **GIVEN** a device that imports the package and sets `rotisseur_dump_frames: true` in its own
  `substitutions:`
- **WHEN** its configuration is validated
- **THEN** the package's probe has `dump_frames: true`

#### Scenario: Recorded frame in the log

- **GIVEN** a probe with `dump_frames` on, on a device at the logger's default level, `DEBUG`
- **WHEN** the probe sends a frame recorded in its driver's fixtures
- **THEN** the log shows one line for it, with the first 8 digits of its characteristic's UUID,
  its length and its bytes, the same as the fixture's
- **AND** the line holds no device address

#### Scenario: Dropped frame still logged

- **GIVEN** a probe with `dump_frames` on, on a device at the logger's default level
- **WHEN** the probe sends a frame that the core drops, such as one of the wrong length
- **THEN** the log shows the frame's line, then the warning that says why it was dropped

#### Scenario: Log hidden above DEBUG

- **GIVEN** a probe with `dump_frames` on, on a device whose `logger:` sets the gateway's level to
  `INFO`
- **WHEN** the probe sends frames
- **THEN** the log shows no frame line, and the gateway's other lines at `INFO` and above still
  show

### Requirement: Event stream

A device that adds ESPHome's `web_server` block to the gateway SHALL stream every Rotisseur entity
to the local network as server-sent events on `/events`, each event naming its entity by the name
the core holds, so that a client follows the cook without Home Assistant. The package SHALL NOT
turn the web server on itself, since it opens a port to the local network.

#### Scenario: Package with a web server

- **GIVEN** a device that imports the package and adds a `web_server` block
- **WHEN** it is compiled for a supported chip
- **THEN** the build succeeds

#### Scenario: Package alone

- **GIVEN** a device that imports the package and adds no `web_server` block
- **WHEN** its configuration is validated
- **THEN** it holds no web server

### Requirement: Event stream documented

The component's README SHALL document the block to add, the stream's address, what each entity's
event carries, how a value reads unknown, that the stream is open to anyone on the local network
unless the block sets a password, that a client reads the entities by their standard names and
that a person renames them in Home Assistant, how each probe's device appears in the entities' ids,
and how to keep the elapsed cooking time out of Home Assistant's recorder.

#### Scenario: Stream documented

- **WHEN** the component's README is checked
- **THEN** it gives the `web_server` block, the `/events` address, the event of each of the thirteen
  entities with its name, the unknown value, the warning about the local network, the advice to
  rename in Home Assistant, the id of an entity on a probe's device, and the recorder's exclusion

### Requirement: One device per probe

Each probe of the component SHALL take an optional ESPHome device, among those the configuration
declares, which each of its entities that names no device SHALL belong to, so that several probes
keep the standard entity names, one device each. A probe without one SHALL stay on the gateway's
own device, and an entity that names another device SHALL keep it. The README SHALL show several
probes this way.

#### Scenario: Two probes in two devices

- **GIVEN** a configuration with two probes under the standard names, each with a device of its own
- **WHEN** it is validated
- **THEN** it is valid, and each entity belongs to its probe's device

#### Scenario: Two probes on one device

- **GIVEN** a configuration with two probes under the standard names and no device
- **WHEN** it is validated
- **THEN** ESPHome refuses the second entity of the same name

### Requirement: Entity renamed in the configuration

The component SHALL warn, when it validates a configuration, for each of a probe's entities whose
name is not its standard one, naming the entity and its standard name, and for each one that names
another device than its probe's, naming the entity, since a client of the event stream would no
longer find it. The configuration SHALL stay valid.

#### Scenario: Core temperature renamed

- **GIVEN** a probe whose core temperature is named "Meat"
- **WHEN** the configuration is validated
- **THEN** it is valid, and a warning names "Meat" and the standard name "Core temperature"

#### Scenario: Entity on another device

- **GIVEN** a probe with a device, one of whose entities names another device
- **WHEN** the configuration is validated
- **THEN** it is valid, that entity keeps the device it names, and a warning names it

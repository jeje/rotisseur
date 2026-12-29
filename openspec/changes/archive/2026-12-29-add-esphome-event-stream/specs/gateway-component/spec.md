# Spec Delta

## ADDED Requirements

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

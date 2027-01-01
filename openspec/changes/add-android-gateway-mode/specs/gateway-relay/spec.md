# Spec Delta

## MODIFIED Requirements

### Requirement: Lost with the gateway or the stream

The link SHALL turn lost when the gateway's link state reads lost or waiting, and when the stream
closes, unless the gateway last read the probe docked, in which case it SHALL turn docked. A link
lost this way SHALL turn connected again once the gateway reads connected on an open stream.
Before the gateway has read connected, docked or silent on any stream, waiting, lost and the
stream closing SHALL leave the link waiting: a gateway that has not found its probe yet loses
nothing.

#### Scenario: Gateway loses the probe

- **GIVEN** a stream on which the gateway's link state read connected
- **WHEN** it reads lost
- **THEN** the link is lost

#### Scenario: Stream closes

- **GIVEN** a stream on which the gateway's link state read connected
- **WHEN** the stream closes
- **THEN** the link is lost, and the probe was last heard when it last was on that stream

#### Scenario: Stream reopens

- **GIVEN** a link lost when the stream closed
- **WHEN** a new stream opens and the gateway's link state reads connected
- **THEN** the link is connected

#### Scenario: Waiting before any connection

- **GIVEN** a new relay on an open stream
- **WHEN** the gateway's link state reads waiting, then the stream closes
- **THEN** the link is waiting after each

#### Scenario: Lost before any connection

- **GIVEN** a new relay on an open stream, the gateway having lost its probe before the stream
  opened
- **WHEN** the gateway's link state reads lost
- **THEN** the link is waiting, and no probe-lost event is raised

### Requirement: Probes of a gateway listed

A client SHALL find the probes that a gateway follows from the driver entity's events: each gives
the probe's device, the gateway's own or a sub-device, and the key of the driver that follows it.
An event of any other entity, or a key that no driver of the core has, SHALL name no probe. A
client SHALL also find the devices it cannot follow: one whose events carry a probe's standard
entities and no driver entity, and one whose driver entity carries a key that no driver of the core
has.

#### Scenario: Two probes listed

- **GIVEN** the states that a gateway following two probes sends when a client connects, one probe
  on the gateway's own device and one on a device named "Second probe", both Thermomix Sensors
- **WHEN** each event is read for the probe it names
- **THEN** exactly two probes are found, the gateway's own device and "Second probe", each with
  the driver key `thermomix-sensor`, and every other event names none

#### Scenario: Driver the core does not have

- **WHEN** a driver event carries the key `unknown-probe`
- **THEN** it names no probe, and its device is one the client cannot follow

#### Scenario: Standard entities without a driver entity

- **GIVEN** the states that a gateway sends when a client connects, with a probe's standard
  entities on its own device and no driver entity
- **WHEN** every event has been read
- **THEN** no probe is found, and the gateway's own device is one the client cannot follow

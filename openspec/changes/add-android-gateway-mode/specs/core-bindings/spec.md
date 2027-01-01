# Spec Delta

## MODIFIED Requirements

### Requirement: Probe monitor fed by a gateway's event stream

The probe monitor of the bindings SHALL also take a gateway's event stream: its opening, with the
device of the probe it follows, each event's type and data, and its closing, each with the time.
Its snapshot, link state, remaining time, cook events and frame problem SHALL be what the core's
relay gives for the same events, through the accessors used for frames. It SHALL follow its first
source, the other changing nothing, and start afresh on a stream of another device.

#### Scenario: Recorded cook through a gateway's stream

- **GIVEN** the recorded cook, replayed through a gateway on the test clock, each entity it
  publishes written as the event the gateway's web server sends
- **WHEN** the events are passed to a probe monitor of the bindings, and the frames to another
- **THEN** the cook state, target, battery and signal strength are equal at every step, the
  temperatures within 0.005 °C, the remaining time is equal, and the cook events are the same,
  their time to target equal and their temperatures within 0.005 °C

#### Scenario: Another probe's events

- **GIVEN** a probe monitor fed by a gateway's stream for the probe on the gateway's own device
- **WHEN** events of a probe on another device arrive, a core temperature and a link state of lost
  among them
- **THEN** none of its values changes, and its link stays connected

#### Scenario: Stream of another device

- **GIVEN** a probe monitor fed half of the recorded cook through a gateway's stream for the probe on
  the gateway's own device
- **WHEN** a stream opens for the probe on a device named "Second probe", and that probe's events
  arrive
- **THEN** its snapshot, link state, remaining time, cook events and frame problem are those that a
  new monitor gives for the same stream, none carried over from the first probe's cook

#### Scenario: Event the monitor cannot read

- **GIVEN** a probe monitor fed by a gateway's stream
- **WHEN** an event arrives whose data is not an entity's state, such as a log line or text that is
  not JSON
- **THEN** no value changes, and the monitor raises no error

#### Scenario: Monitor fed by frames

- **GIVEN** a probe monitor that has never been given an event stream
- **WHEN** the recorded cook's frames are passed to it
- **THEN** it gives what it gave before this change, with the driver's silence threshold

#### Scenario: Frames after a stream

- **GIVEN** a probe monitor fed half of the recorded cook through a gateway's stream, which then
  closes
- **WHEN** a connection opens and the rest of the cook's frames are passed to it
- **THEN** its snapshot, remaining time and link state are those the stream left, it raises no
  cook event and no error, and its link stays lost

#### Scenario: Stream after frames

- **GIVEN** a probe monitor fed half of the recorded cook's frames
- **WHEN** a gateway's stream opens and the rest of the cook arrives as its events
- **THEN** its snapshot and remaining time are those the frames left, it raises no cook event and
  no error, and it gives no link signal

## ADDED Requirements

### Requirement: Probes of a gateway's stream listed

The bindings SHALL give a client a listing fed a gateway's stream: its opening, each event and the
time. It SHALL give the gateway's name, the probes it follows, each with its device and driver key,
and the devices it cannot follow: those with a probe's standard entities but no driver entity, and
those whose driver key no driver of the core has. It SHALL say it is complete once the web server
has sent every entity it sends on connection, or at the latest 15 s after the stream opened.

#### Scenario: Gateway with two probes

- **GIVEN** the events that a gateway named "Rotisseur gateway" and following two probes sends when
  a client connects, one probe on the gateway's own device and one on a device named "Second
  probe", both Thermomix Sensors, then a state of each probe sent after them
- **WHEN** they are passed to a listing of the bindings
- **THEN** it is complete, and gives the name "Rotisseur gateway", two probes, the gateway's own
  device and "Second probe", each with the driver key `thermomix-sensor`, and no device it cannot
  follow

#### Scenario: Gateway without a driver entity

- **GIVEN** the events of a gateway that publishes a probe's standard entities on its own device,
  with no driver entity
- **WHEN** they are passed to a listing, and it completes
- **THEN** it gives no probe, and the gateway's own device as one it cannot follow, for want of a
  driver entity

#### Scenario: Driver the core does not have

- **GIVEN** the events of a gateway whose probe on "Second probe" has a driver entity that carries
  the key `unknown-probe`
- **WHEN** they are passed to a listing, and it completes
- **THEN** "Second probe" is not among its probes, and is a device it cannot follow, for a driver
  the core does not have, with the key `unknown-probe`

#### Scenario: Device that follows no probe

- **GIVEN** the events of an ESPHome device whose entities carry none of a probe's standard names
- **WHEN** they are passed to a listing, and it completes
- **THEN** it gives no probe and no device it cannot follow

#### Scenario: Complete after the states sent on connection

- **GIVEN** a listing given the opening of a stream and the states that a gateway sends when a
  client connects, a keep-alive among them
- **WHEN** the first state the gateway sends after them arrives
- **THEN** the listing is complete, and was not before it, the keep-alive included

#### Scenario: Complete at the latest 15 s after the opening

- **GIVEN** a listing given the opening of a stream at time T, then the states sent on connection,
  then no other event
- **WHEN** the test clock reaches T + 14 s, then T + 15 s
- **THEN** the listing is not complete at T + 14 s, and is complete at T + 15 s

#### Scenario: Probes found before the listing completes

- **GIVEN** a listing given the opening of a stream and the first half of the states that a gateway
  following two probes sends on connection, the first probe's driver entity among them
- **WHEN** the client reads it
- **THEN** it is not complete, and gives the first probe

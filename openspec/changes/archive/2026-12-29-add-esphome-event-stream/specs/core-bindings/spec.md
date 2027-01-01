# Spec Delta

## ADDED Requirements

### Requirement: Probe monitor fed by a gateway's event stream

The probe monitor of the bindings SHALL also take a gateway's event stream: when it opens, with the
device of the probe it follows, each event as its type and data arrive, and when it closes, each
with the time. Its snapshot, link state, remaining time, cook events and frame problem SHALL then be
what the core's relay gives for the same events, through the same accessors as for frames. A
monitor SHALL follow one source.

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

#### Scenario: Event the monitor cannot read

- **GIVEN** a probe monitor fed by a gateway's stream
- **WHEN** an event arrives whose data is not an entity's state, such as a log line or text that is
  not JSON
- **THEN** no value changes, and the monitor raises no error

#### Scenario: Monitor fed by frames

- **GIVEN** a probe monitor that has never been given an event stream
- **WHEN** the recorded cook's frames are passed to it
- **THEN** it gives what it gave before this change, with the driver's silence threshold

### Requirement: Link signal of a gateway

A probe monitor fed by a gateway's event stream SHALL give the gateway's link signal, as the relay
keeps it, so that a client shows it where it shows its own link's signal; fed by frames, it SHALL
give none, since the client reads its own link.

#### Scenario: Link signal through the monitor

- **GIVEN** a probe monitor fed by a gateway's stream, and another fed by frames
- **WHEN** the gateway's link signal event carries -60
- **THEN** the first gives -60 dBm, and the second gives none

### Requirement: Probe named by a gateway's event

The bindings SHALL give, for one event of a gateway's stream, the probe that its driver entity
names: the device it is on, or the gateway's own device, and its driver's key. Any other event, or
a key that no driver of the core has, SHALL name no probe.

#### Scenario: Probe named by an event

- **WHEN** the driver event of a probe on a device named "Second probe", the driver event of a
  probe on the gateway's own device, and a link-state event are read for the probe they name
- **THEN** the first gives "Second probe" and `thermomix-sensor`, the second gives the gateway's
  own device and `thermomix-sensor`, and the third gives none

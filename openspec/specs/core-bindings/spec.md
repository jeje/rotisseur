# core-bindings Specification

## Purpose

Lets a client written in another language, such as the Android app, use the core: the registered
drivers as data, the scan rule and probe sessions, with the same results as the core itself.

## Requirements

### Requirement: Drivers as data

The bindings SHALL list every registered driver, in the core's order, with its key, name,
capabilities, discovery filter and connection script, equal to what the core declares, so that a
client scans, filters and connects without knowing any probe type.

#### Scenario: Same drivers as the core

- **WHEN** a test lists the drivers through the bindings and through the core
- **THEN** both lists hold the same drivers in the same order, each with the same key, name,
  capabilities, discovery filter and connection script

### Requirement: Same scan rule

The bindings SHALL say which driver claims an advertisement, by its key, with the core's scan rule:
a device that no driver claims, or that two drivers claim, has no claimant.

#### Scenario: Every recorded advertisement

- **GIVEN** every recorded advertisement under the probe fixtures, as its advertising packet alone
  and with its scan response
- **WHEN** each is passed to the bindings
- **THEN** the bindings return the key of the driver the core returns, or no key when the core
  returns no driver

### Requirement: Session by driver key

A client SHALL open a probe session from a driver key. A key that no registered driver has SHALL
be reported to the client as an error, never as a crash, so that a saved probe whose driver was
retired does not stop the app.

#### Scenario: Session from the scan

- **GIVEN** the recorded advertisement of a supported probe
- **WHEN** a session is opened from the key the bindings return for it, and fed a recorded status
  frame
- **THEN** its snapshot reports the cook

#### Scenario: Unknown driver key

- **WHEN** a session is opened with a key that no registered driver has
- **THEN** the bindings report an unknown driver, and the test goes on

### Requirement: Same snapshots as the core

A session opened through the bindings SHALL decode frames as the core does: after each frame, the
same result, accepted or rejected with the same reason, and the same snapshot.

#### Scenario: Every recorded frame

- **GIVEN** every recorded frame file under the probe fixtures
- **WHEN** each frame is fed, at its recorded time, to a session through the bindings and to a
  session of the core
- **THEN** after each frame both report the same result and the same snapshot

#### Scenario: Key frames from a client test

- **GIVEN** the key frames listed with their expected values in the probe fixtures
- **WHEN** a client test, written in the client's language, feeds them through the bindings
- **THEN** each snapshot holds the expected values

#### Scenario: Damaged frame

- **GIVEN** a valid recorded frame with one byte altered
- **WHEN** it is fed through the bindings after a valid frame
- **THEN** the bindings report the core's reason for rejecting it, as an error, and the snapshot
  keeps the values of the previous frame

### Requirement: Time given by the client

The client SHALL give the time of each frame and of each disconnection, in milliseconds on a
monotonic clock that keeps counting while the device sleeps. The bindings SHALL never read a clock
of their own, so that the same frames at the same times always give the same snapshot.

#### Scenario: Replay at recorded times

- **GIVEN** a recorded frame file
- **WHEN** it is fed twice through the bindings, each time to a new session, at its recorded times
- **THEN** both runs give the same snapshots, and each reading carries the time given with its
  frame

### Requirement: Disconnection reported as the core does

When the client reports the end of a connection, the bindings SHALL say whether the probe was
docked or the link was lost, as the core does.

#### Scenario: Every recorded disconnection

- **GIVEN** every disconnection in the recorded frame files
- **WHEN** it is reported through the bindings at its recorded time, after the frames before it
- **THEN** the bindings say docked or lost as the core does

### Requirement: Bindings name no probe

The bindings SHALL reach the drivers only through the core's registry and SHALL offer no way to
write to a probe or to request bonding, so that adding a driver changes neither the bindings nor
the clients' code that uses them.

#### Scenario: Dependencies of the bindings

- **WHEN** the test lists what the bindings depend on
- **THEN** they reach drivers only through the core's registry, never a driver directly

#### Scenario: Operations a client can be asked to perform

- **WHEN** the test lists the kinds of connection script operation the bindings can express
- **THEN** it finds only reads and notification subscriptions

### Requirement: Same probe listing as the core

The bindings SHALL give a client the core's probe listing: the address key of an address, the
probe labels of a list of driver keys, the short label of a probe label, the scan signal level of a
signal strength, and the presence of a saved probe, each equal to what the core returns. The
presence SHALL take its times from the client, on the wall clock in milliseconds since the Unix
epoch, since a last-seen time outlives the app's process; the bindings still read no clock of their
own.

#### Scenario: Same listing as the core

- **GIVEN** made-up addresses in both cases, lists of driver keys with registered and unknown keys,
  probe labels with and without a number for registered and unknown keys, signal strengths either
  side of each threshold, and last-seen times either side of the nearby window
- **WHEN** each is passed to the bindings and to the core
- **THEN** both return the same address keys, labels, short labels, signal levels and presences

### Requirement: Probe monitor

The bindings SHALL give a client one object per monitored probe, opened from a driver key, that
takes each frame, each end of connection and the time, and gives back the snapshot, the link state,
the remaining time and the cook events raised, each equal to what the core's session, link tracker,
cook progress and cook events give for the same inputs. A client that restarts SHALL be able to
give it back the core the cook under way started from, which it keeps for that cook and not for a
new one.

#### Scenario: Recorded cook through the bindings

- **GIVEN** the recorded cook of a supported probe, replayed on a test clock
- **WHEN** each frame is passed to a probe monitor of the bindings and to the core
- **THEN** both give the same snapshots, link states, remaining times and cook events

#### Scenario: Starting core given back after a restart

- **GIVEN** a probe monitor opened again after a restart, and given back the core a cook started
  from
- **WHEN** the next frames show that cook carried on
- **THEN** its progress counts from the core given back
- **AND WHEN** a new cook starts instead
- **THEN** its progress counts from its own starting core

### Requirement: Frame problem through the probe monitor

The probe monitor of the bindings SHALL give the frame problem, equal to what the core's frame
problems give for the same frames, with its code, its kind of error, its content, its count and its
text. A frame it rejects SHALL still be returned to the client as an error.

#### Scenario: Cut frames through the bindings

- **GIVEN** a probe monitor of the bindings for a supported probe
- **WHEN** three of its cook status frames arrive cut short in a row
- **THEN** each is rejected with its error, as the core rejects it, and the monitor gives the frame
  problem "F1 · status · 3", with its code, its kind of error, its content and its count

#### Scenario: No problem through the bindings

- **GIVEN** a probe monitor of the bindings for a supported probe
- **WHEN** its frames arrive whole
- **THEN** the monitor gives no frame problem

### Requirement: Same frame log as the core

The bindings SHALL give a client a frame log, made from a driver's key, whose lines are the ones
the core writes for the same driver, events and clock readings, so that every client writes the
same lines without formatting them itself. A key that no driver has SHALL give a frame log that
names no characteristic.

#### Scenario: Recorded frames through the bindings

- **GIVEN** every recorded frame file under a driver's probe folder
- **WHEN** a test writes the frame log of its connection and its frames through the bindings and
  through the core
- **THEN** both give the same lines, in the same order

#### Scenario: Unknown driver key

- **WHEN** a client makes a frame log from a key that no driver has, and a frame arrives
- **THEN** its line gives the characteristic's UUID in place of a name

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

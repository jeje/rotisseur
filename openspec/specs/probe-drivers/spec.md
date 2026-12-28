# probe-drivers Specification

## Purpose

Defines how Rotisseur discovers, connects to and decodes any probe type, the same way on every
client.

## Requirements

### Requirement: Discovery filter

Each driver SHALL declare how its probe is recognised in Bluetooth advertisements as data that a
client can hand to a system scanner: a list of rules, any of which recognises the probe, each rule
holding conditions that must all match, at most one exact local name and at most one advertised
service. A scan SHALL list a device only when exactly one driver's filter matches it, so that it
lists supported probes only and never connects with the wrong driver.

#### Scenario: Supported probe found

- **GIVEN** a recorded advertisement of a supported probe, advertising packet and scan response,
  with its unit identifier masked
- **WHEN** the drivers' discovery filters are applied
- **THEN** exactly one driver claims it

#### Scenario: Unrelated device ignored

- **GIVEN** the synthetic advertisement of a device no driver supports
- **WHEN** the discovery filters are applied
- **THEN** no driver claims it

#### Scenario: Probe without a driver ignored

- **GIVEN** the recorded advertisement of a probe that has no driver yet
- **WHEN** the discovery filters are applied, to its advertising packet alone and with its scan
  response
- **THEN** no driver claims it

#### Scenario: Well-formed filters

- **WHEN** the test lists every registered driver's discovery filter
- **THEN** each filter has at least one rule, and each rule at least one condition, with at most
  one local name and one service

### Requirement: Recognised from the advertising packet alone

A driver's discovery filter SHALL recognise its probe from the advertising packet alone, without
the scan response, so that passive scanners, which never request a scan response, list the same
probes as active ones.

#### Scenario: Advertising packet alone

- **GIVEN** the advertising packet of a supported probe's recorded advertisement, without its scan
  response
- **WHEN** the drivers' discovery filters are applied
- **THEN** the driver of that probe claims it, and no other

### Requirement: Filters never overlap

The discovery filters of the registered drivers SHALL never claim the same recorded
advertisement, so that adding a driver cannot take over a probe that another driver supports.

#### Scenario: Every recorded advertisement

- **GIVEN** every recorded advertisement under the probe fixtures, as its advertising packet alone
  and with its scan response
- **WHEN** every registered driver's discovery filter is applied
- **THEN** at most one driver claims it, and only the driver of the probe it was recorded from

### Requirement: Stable driver key

Each driver SHALL carry a key, which is also the name of its folder under `probes/`, so that a
client can save a probe with it. A key SHALL never change and SHALL never be given to another
driver, so that a saved probe finds its driver again after an update.

#### Scenario: Keys match the probe folders

- **WHEN** the test lists every registered driver
- **THEN** their keys are unique, and each names a folder under `probes/`

#### Scenario: Keys are frozen

- **GIVEN** the list of every driver key ever recorded in the tests, and of the retired ones
  among them
- **WHEN** the registered drivers are listed
- **THEN** every registered driver's key is recorded and not retired, and every recorded key
  belongs to a registered driver or is retired

### Requirement: Session from the scan

The driver a scan lists SHALL open the session that decodes its probe's frames, so that a client
connects and decodes without naming the probe type.

#### Scenario: Session from the scan

- **GIVEN** the recorded advertisement of a supported probe
- **WHEN** a session is opened from the driver the scan lists and fed a recorded status frame
- **THEN** it reports the cook

### Requirement: Read-only connection

A driver SHALL only read characteristics and subscribe to notifications, and SHALL never request
bonding. A probe that requires a write SHALL bring it into the driver contract through its own
change, with the section of `docs/PROTOCOL.md` that documents it.

#### Scenario: Connection script audit

- **WHEN** the test lists every operation in a driver's connection script
- **THEN** it finds only reads and notification subscriptions

### Requirement: Damaged frames rejected

When a probe protocol carries a checksum, the driver SHALL drop a frame whose checksum does not
match and keep the last good values.

#### Scenario: Corrupted frame

- **GIVEN** a valid fixture frame with one byte altered
- **WHEN** it is decoded after a valid frame
- **THEN** it is rejected and the values of the previous frame remain

### Requirement: Silence threshold

Each driver SHALL declare its silence threshold: how long a connection may go without new readings
from its probe before it counts as silent. The threshold SHALL be longer than any gap between two
new readings in the recordings of its probe while it stays within reach, so that a quiet probe is
told from a lost one the same way on every client.

#### Scenario: Every recorded frame file

- **GIVEN** every recorded frame file under the probe fixtures in which the probe stays within
  reach
- **WHEN** its frames are decoded by the driver of the probe it was recorded from, up to its
  disconnection
- **THEN** no gap between two new readings of the probe reaches that driver's silence threshold

### Requirement: Frame contents named

Each driver SHALL name what each characteristic it decodes carries, as one of temperatures, cook
status, cook setup or battery, and SHALL name nothing for a characteristic it does not decode, so
that the core counts rejected frames by content without knowing the probe.

#### Scenario: Characteristics of the connection script

- **WHEN** the test lists every characteristic in a driver's connection script
- **THEN** the driver names a content for each of them

#### Scenario: Characteristic not decoded

- **WHEN** the driver is asked for the content of a characteristic outside its connection script
- **THEN** it names none

### Requirement: Characteristic names

Each driver SHALL name each characteristic it knows by the name the protocol document gives it,
at least every characteristic of its connection script and every one it names a content for, with
no name or characteristic given twice, so that a client names the characteristic of a frame in a
diagnostic and a recording without knowing the probe.

#### Scenario: Characteristics a driver uses

- **WHEN** the test lists every characteristic of a driver's connection script
- **THEN** the driver names each of them, no name or characteristic appears twice in its list, and
  no name holds a character that JSON escapes

#### Scenario: Names of the recordings

- **GIVEN** every recorded frame file under a driver's probe folder
- **WHEN** the characteristic of each recorded frame is looked up by its name in the driver's list
- **THEN** the driver knows it, so every characteristic whose frames it decodes in a recording is
  named

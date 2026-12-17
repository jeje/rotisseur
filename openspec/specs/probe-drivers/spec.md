# probe-drivers Specification

## Purpose

Defines how Rotisseur discovers, connects to and decodes any probe type, the same way on every
client.

## Requirements

### Requirement: Discovery filter

Each driver SHALL declare how its probe is recognised in Bluetooth advertisements, and a scan SHALL
list a device only when exactly one driver claims it, so that it lists supported probes only and
never connects with the wrong driver.

#### Scenario: Supported probe found

- **GIVEN** a recorded advertisement of a supported probe, with its unit identifier masked
- **WHEN** the drivers' discovery filters are applied
- **THEN** exactly one driver claims it

#### Scenario: Unrelated device ignored

- **GIVEN** the synthetic advertisement of a device no driver supports
- **WHEN** the discovery filters are applied
- **THEN** no driver claims it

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

# Spec Delta

## Purpose

Defines how Rotisseur discovers, connects to and decodes any probe type, the same way on every
client.

## ADDED Requirements

### Requirement: Discovery filter

Each driver SHALL declare how its probe is recognised in Bluetooth advertisements, so that a scan
lists supported probes only.

#### Scenario: Supported probe found

- **GIVEN** a recorded advertisement of a supported probe, with its unit identifier masked
- **WHEN** the drivers' discovery filters are applied
- **THEN** exactly one driver claims it

#### Scenario: Unrelated device ignored

- **GIVEN** a recorded advertisement of a device no driver supports
- **WHEN** the discovery filters are applied
- **THEN** no driver claims it

### Requirement: Read-only connection

A driver SHALL only read characteristics and subscribe to notifications, unless `docs/PROTOCOL.md`
documents a write that its probe requires, and SHALL never request bonding.

#### Scenario: Connection script audit

- **WHEN** the test lists every operation in a driver's connection script
- **THEN** it finds only reads, notification subscriptions and documented writes

### Requirement: Damaged frames rejected

When a probe protocol carries a checksum, the driver SHALL drop a frame whose checksum does not
match and keep the last good values.

#### Scenario: Corrupted frame

- **GIVEN** a valid fixture frame with one byte altered
- **WHEN** it is decoded after a valid frame
- **THEN** it is rejected and the values of the previous frame remain

### Requirement: One decoder, every client

Every client SHALL decode a given probe with the same implementation, checked against the same
fixtures.

#### Scenario: Fixture suite on every build

- **WHEN** the fixture suite runs against the app core and against the gateway decoder
- **THEN** both produce the expected values for every fixture frame

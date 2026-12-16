# Spec Delta

## Purpose

Reads the Thermomix Sensor through its charger, read-only, following `docs/PROTOCOL.md`, while a
Thermomix keeps driving the cook.

## ADDED Requirements

### Requirement: Charger discovery

The driver SHALL recognise the charger by the service it advertises (`docs/PROTOCOL.md` § 2).

#### Scenario: Charger advertising

- **GIVEN** the recorded charger advertisement, with its unit identifier masked
- **WHEN** the discovery filter is applied
- **THEN** the Thermomix Sensor driver claims it

### Requirement: Core and ambient temperatures

The driver SHALL take the core and ambient temperatures from `EstimatorCookStatus` frames that
pass their checksum, and from `ProbeTemp` only when the connection delivers no
`EstimatorCookStatus` frames (`docs/PROTOCOL.md` § 4.1 and § 4.2).

#### Scenario: Frame at rest

- **GIVEN** the `EstimatorCookStatus` fixture frame recorded at rest
- **WHEN** it is decoded
- **THEN** the core is 20.625 °C and the ambient 23.0 °C

#### Scenario: Status frames first

- **GIVEN** the recorded cook, with `ProbeTemp` and `EstimatorCookStatus` frames interleaved
- **WHEN** it is replayed
- **THEN** every reported temperature comes from the latest valid `EstimatorCookStatus` frame

#### Scenario: Fallback on ProbeTemp

- **GIVEN** the recorded cook with its `EstimatorCookStatus` frames removed
- **WHEN** it is replayed
- **THEN** the core and ambient come from `ProbeTemp`, starting at 5.625 °C and 19.0625 °C

### Requirement: Cook state mapping

The driver SHALL map the charger's cook states `00`, `01`, `02` and `06` to idle, target set,
cooking and target reached; any other value SHALL map to unknown.

#### Scenario: Target reached

- **GIVEN** the first fixture frame recorded in state `06`
- **WHEN** it is decoded
- **THEN** the state is target reached, the core 65.0 °C and the remaining time zero

### Requirement: Remaining time from the charger

The driver SHALL report the remaining time computed by the charger in the cooking and target
reached states only, and no estimate while the charger reports none.

#### Scenario: Before the first estimate

- **GIVEN** the first fixture frame recorded in state `02`
- **WHEN** it is decoded
- **THEN** the remaining time is absent and the elapsed cooking time is zero

#### Scenario: First estimate

- **GIVEN** the fixture frame recorded 547 s after the cook was set up
- **WHEN** it is decoded
- **THEN** the remaining time is 2,671 s

#### Scenario: Idle charger

- **GIVEN** the fixture frame recorded at rest, whose remaining-time field holds zero
- **WHEN** it is decoded
- **THEN** no remaining time is reported, so no client shows a finished cook

### Requirement: Elapsed cooking time

The driver SHALL read the elapsed cooking time as a signed number of seconds and report none when
it is negative (`docs/PROTOCOL.md` § 4.2).

#### Scenario: Time to target

- **GIVEN** the first fixture frame recorded in state `06`
- **WHEN** it is decoded
- **THEN** the elapsed cooking time is 1,594 s

#### Scenario: Cook reset after the target

- **GIVEN** the first fixture frame recorded in state `00` after the target, whose elapsed field
  reads `0xFFFFFF7F`
- **WHEN** it is decoded
- **THEN** no elapsed cooking time is reported

### Requirement: Cook target

The driver SHALL read the target core temperature that the Thermomix wrote to
`EstimatorCookSetup`, without ever writing it.

#### Scenario: Target set on the Thermomix

- **GIVEN** the `EstimatorCookSetup` fixture frames of the recorded cook
- **WHEN** they are decoded
- **THEN** each gives a target of 65.0 °C

### Requirement: Checksum verified

The driver SHALL verify the checksum of every `EstimatorCookStatus` frame (`docs/PROTOCOL.md`
§ 4.2) and drop frames that fail.

#### Scenario: Every recorded frame passes

- **WHEN** every `EstimatorCookStatus` fixture frame is checked
- **THEN** all pass, and the same frames with their checksum altered all fail

### Requirement: Coexistence with the Thermomix

The driver SHALL leave the charger's other connection slot and the Thermomix's cook untouched:
no write, no bonding.

#### Scenario: Connection script audit

- **WHEN** the test lists every operation in the Thermomix Sensor connection script
- **THEN** it finds only reads and notification subscriptions, and no bonding request

### Requirement: Probe docked

The driver SHALL report the probe as docked when the charger signals it (`docs/PROTOCOL.md`
§ 4.5), and treat the disconnection that follows as expected, not as a failure.

#### Scenario: End of a cook

- **GIVEN** the end of the recorded cook: the docking report, then the charger's disconnection
  about 5.5 s later
- **WHEN** it is replayed
- **THEN** the driver reports the probe as docked before the disconnection, and raises no error

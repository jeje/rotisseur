# thermomix-sensor-driver Specification

## Purpose

Reads the Thermomix Sensor through its charger, read-only, following `docs/PROTOCOL.md`, while a
Thermomix keeps driving the cook.

## Requirements

### Requirement: Charger discovery

The driver SHALL recognise the charger by the service it advertises in its advertising packet
(`docs/PROTOCOL.md` § 2). Its name, sent only in the scan response, SHALL NOT be a discovery
criterion.

#### Scenario: Charger advertising

- **GIVEN** the recorded charger advertisement, advertising packet and scan response, with its
  unit identifier masked
- **WHEN** the discovery filter is applied
- **THEN** the Thermomix Sensor driver claims it

#### Scenario: Charger advertising packet alone

- **GIVEN** the charger's recorded advertising packet, without its scan response
- **WHEN** the discovery filter is applied
- **THEN** the Thermomix Sensor driver claims it

### Requirement: Core and ambient temperatures

The driver SHALL take the core and ambient temperatures from `EstimatorCookStatus` frames that
pass their checksum, and from `ProbeTemp` only while no valid `EstimatorCookStatus` frame has
arrived in the last 5 seconds (`docs/PROTOCOL.md` § 4.1 and § 4.2). Status frames come about every
second; the recordings never go 1.2 s without one. The signal comes from status frames only: once
they stop, the driver SHALL no longer report it.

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

#### Scenario: Status frames stop

- **GIVEN** the recorded cook with its `EstimatorCookStatus` frames removed after 600 s
- **WHEN** it is replayed
- **THEN** the core and ambient come from the last status frame for 5 s, then from `ProbeTemp`,
  and the signal is no longer reported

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
`EstimatorCookSetup`, without ever writing it, and report no target in the idle state: once a cook
ends, the setup keeps its last target, which no longer applies. A new cook SHALL report no target
until its own setup arrives. While no valid
`EstimatorCookStatus` frame has arrived in the last 5 seconds, it SHALL also take the cook state
from the setup's first byte (`docs/PROTOCOL.md` § 4.7).

#### Scenario: Target set on the Thermomix

- **GIVEN** the `EstimatorCookSetup` fixture frames of the recorded cook in the cooking and target
  reached states
- **WHEN** they are decoded
- **THEN** each gives a target of 65.0 °C

#### Scenario: Cook ended

- **GIVEN** the last `EstimatorCookSetup` fixture frame of the recorded cook, `00200800000000`
- **WHEN** it is decoded
- **THEN** the state is idle and there is no target

#### Scenario: New cook after an ended one

- **GIVEN** the recorded cook, replayed to its end
- **WHEN** its first status frame in the target set state arrives again, then its first
  `EstimatorCookSetup` frame
- **THEN** no target is reported until that setup, then a target of 65.0 °C

#### Scenario: Setup changed before the first status

- **GIVEN** a session that read the setup at rest, seven zero bytes
- **WHEN** the setup notification `02200800000000` arrives before any status frame
- **THEN** the state is cooking and the target 65.0 °C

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

### Requirement: Subscribed before read

The connection script SHALL subscribe to each characteristic it reads before reading it, so that no
change falls between the read and the first notification, and SHALL read before subscribing to
`EstimatorCookStatus`, so that the target and the docking state are known before the first status.

#### Scenario: Subscribed before read

- **WHEN** the test walks the Thermomix Sensor connection script
- **THEN** every characteristic it reads was subscribed to before, and every read comes before the
  `EstimatorCookStatus` subscription

### Requirement: Probe docked

The driver SHALL report the probe as docked when the charger signals it (`docs/PROTOCOL.md`
§ 4.5), and treat the disconnection that follows as expected, not as a failure.

#### Scenario: End of a cook

- **GIVEN** the end of the recorded cook: the docking report, then the charger's disconnection
  about 5.5 s later
- **WHEN** it is replayed
- **THEN** the driver reports the probe as docked before the disconnection, and raises no error

### Requirement: Probe out of the charger's reach

A status frame in which the charger reports the probe out of its reach (`docs/PROTOCOL.md` § 4.2,
byte 0) SHALL bring no reading: the core and ambient temperatures, and the times they were
received, SHALL stay as they were, the signal SHALL no longer be reported, and the cook status
SHALL stay as last reported. The charger then repeats its last values, so taking them would report
a probe that is no longer heard. Such a frame still counts as a valid status frame for the
`ProbeTemp` fallback.

#### Scenario: Probe out of the charger's reach

- **GIVEN** the recording of the probe taken out of its charger's reach
- **WHEN** it is replayed through the status frames in which the charger reports the probe out of
  its reach
- **THEN** the core and ambient stay at 23.5 °C, received at the time of the last status frame
  before them, the signal is no longer reported, and the cook status is unchanged

#### Scenario: Probe back within reach

- **GIVEN** the same recording, replayed to the end of those frames
- **WHEN** the next status frame is decoded
- **THEN** the core and ambient are 20.1875 °C, received at the time of that frame

### Requirement: Ambient never below the core

The Thermomix Sensor computes its ambient and never reports it below its core (`docs/PROTOCOL.md`
§ 4.1): this is the driver's statement that `cook-screen` › Ambient tile hint relies on. The
driver SHALL pass both temperatures as the probe sends them, without raising, lowering or hiding
an ambient equal to the core.

#### Scenario: Recorded fixtures

- **GIVEN** the recordings on a desk, of a cook and out of the charger's reach
- **WHEN** each is replayed
- **THEN** no reading has its ambient below its core

#### Scenario: Ambient equal to the core

- **GIVEN** the recording out of the charger's reach
- **WHEN** it is replayed
- **THEN** some readings have their ambient equal to their core, and both are reported as sent

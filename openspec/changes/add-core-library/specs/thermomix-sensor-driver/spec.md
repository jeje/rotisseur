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

The driver SHALL decode the core and ambient temperatures from `ProbeTemp` and
`EstimatorCookStatus` (`docs/PROTOCOL.md` § 4.1 and § 4.2).

#### Scenario: Frame at rest

- **GIVEN** the `EstimatorCookStatus` fixture frame recorded at rest
- **WHEN** it is decoded
- **THEN** the core is 20.625 °C and the ambient 23.0 °C

#### Scenario: Both characteristics agree

- **GIVEN** a `ProbeTemp` frame and an `EstimatorCookStatus` frame recorded within one second
- **WHEN** both are decoded
- **THEN** they give the same core and ambient values

### Requirement: Cook state mapping

The driver SHALL map the charger's cook states `00`, `01`, `02` and `06` to idle, target set,
cooking and target reached; any other value SHALL map to unknown.

#### Scenario: Target reached

- **GIVEN** the fixture frame recorded when the target was reached
- **WHEN** it is decoded
- **THEN** the state is target reached and the remaining time is zero

### Requirement: Remaining time from the charger

The driver SHALL report the remaining time computed by the charger, and no estimate while the
charger reports none.

#### Scenario: Before the first estimate

- **GIVEN** a fixture frame recorded while cooking, before the charger's first estimate
- **WHEN** it is decoded
- **THEN** the remaining time is absent and the elapsed cooking time is present

### Requirement: Cook target

The driver SHALL read the target core temperature that the Thermomix wrote to
`EstimatorCookSetup`, without ever writing it.

#### Scenario: Target set on the Thermomix

- **GIVEN** the `EstimatorCookSetup` fixture frame recorded after a 65 °C target was set
- **WHEN** it is decoded
- **THEN** the target is 65.0 °C

### Requirement: Checksum verified

The driver SHALL verify the checksum of every `EstimatorCookStatus` frame (`docs/PROTOCOL.md`
§ 4.2) and drop frames that fail.

#### Scenario: Every recorded frame passes

- **WHEN** every `EstimatorCookStatus` fixture frame is checked
- **THEN** all pass, and the same frames with their checksum altered all fail

### Requirement: Coexistence with the Thermomix

The driver SHALL leave the charger's other connection slot and the Thermomix's cook untouched:
no write, no bonding.

#### Scenario: Cook driven by a Thermomix

- **GIVEN** the fixture session recorded while a Thermomix drove the cook
- **WHEN** the driver replays its connection script against it
- **THEN** it issues no write other than notification subscriptions

### Requirement: Probe docked

The driver SHALL report the probe as docked when the charger signals it (`docs/PROTOCOL.md`
§ 4.5), and treat the disconnection that follows as expected, not as a failure.

#### Scenario: End of a cook

- **GIVEN** the fixture sequence recorded when the probe went back into its charger
- **WHEN** it is replayed
- **THEN** the driver reports the probe as docked before the link closes, and raises no error

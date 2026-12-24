# Spec Delta

## Purpose

Reads the ThermoPro TP904 and its two wired probes, following the TP904's own recordings and the
protocol section of `probes/thermopro-tp904/README.md`.

## ADDED Requirements

### Requirement: Discovery by name

The driver SHALL recognise the TP904 by its exact local name, which its advertising packet
carries. Its service, sent only in the scan response, SHALL NOT be a discovery criterion, and no
other name SHALL be.

#### Scenario: TP904 advertising packet alone

- **GIVEN** the TP904's recorded advertising packet, without its scan response
- **WHEN** the discovery filters are applied
- **THEN** the TP904 driver claims it, and no other driver does

#### Scenario: TP904 with its scan response

- **GIVEN** the TP904's recorded advertising packet and scan response
- **WHEN** the discovery filters are applied
- **THEN** the TP904 driver claims it, and no other driver does

### Requirement: Login on connection

The TP904 sends no reading until a client writes a login. The driver's connection script SHALL
subscribe to the TP904's answers, then write the login that `probes/thermopro-tp904/README.md`
documents, once, and SHALL write nothing else.

#### Scenario: Connection script

- **WHEN** a client asks the TP904 driver for its connection script
- **THEN** it gets a subscription to the answer characteristic, then one write of the documented
  login to the command characteristic, and no other write

#### Scenario: Readings after the login alone

- **GIVEN** the recording of a TP904 that received the login alone, after being switched off and
  on
- **WHEN** its frames are fed to a TP904 session
- **THEN** every frame decodes, and the readings report both probes

### Requirement: Two probe temperatures

The driver SHALL report probe 1 as the core channel and probe 2 as the ambient channel, in
degrees Celsius whatever unit the TP904 displays, each with the time its frame was received.

#### Scenario: Both probes plugged in

- **GIVEN** a recorded TP904 frame with both probes plugged in
- **WHEN** it is decoded
- **THEN** the snapshot holds a core channel and an ambient channel with the recording's expected
  values, in degrees Celsius

#### Scenario: Display in Fahrenheit

- **GIVEN** a recorded TP904 frame taken while the display shows degrees Fahrenheit
- **WHEN** it is decoded
- **THEN** its channels hold the same degrees Celsius as the recording's reference thermometer
  expects

### Requirement: Probe not plugged in

A probe that is not plugged in SHALL leave its channel empty, never at zero, and the other
probe's channel SHALL still be reported.

#### Scenario: Only probe 1 plugged in

- **GIVEN** a recorded TP904 frame with probe 1 plugged in and probe 2 not
- **WHEN** it is decoded
- **THEN** the snapshot holds a core channel and no ambient channel

#### Scenario: No probe plugged in

- **GIVEN** a recorded TP904 frame with no probe plugged in
- **WHEN** it is decoded
- **THEN** the snapshot holds no channel, and the probe is not counted as heard

### Requirement: TP904 capabilities

The driver SHALL declare the core and ambient channels, and SHALL NOT declare target,
remaining time, elapsed time or battery until the TP904's recordings establish them.

#### Scenario: Declared capabilities

- **WHEN** a client asks the TP904 driver for its capabilities
- **THEN** it lists core and ambient, and nothing the TP904's protocol section does not establish

### Requirement: End of the TP904's link

The TP904 has no charger: when its connection ends, the driver SHALL report the probe lost, never
docked, unless the TP904 refused the login on that connection.

#### Scenario: Connection ended

- **GIVEN** a TP904 session that decoded a recorded frame
- **WHEN** the connection ends
- **THEN** the driver reports the probe lost

### Requirement: Login refused

When the TP904 answers the login with `0F` as its first payload byte, the driver SHALL report the
login refused on that connection, and its end as a refused login rather than a lost probe. An answer
starting `0A` SHALL leave the login not refused, and any other answer the session as it was. That
`0F` means a refusal is a hypothesis: recorded once, for a login of nine zero bytes.

#### Scenario: Accepted login

- **GIVEN** the recorded answer to the login after a power cycle
- **WHEN** the driver decodes it
- **THEN** the login is not refused

#### Scenario: Refused login

- **GIVEN** the answer the TP904's protocol section documents for a refused login
- **WHEN** the driver decodes it, then the connection ends
- **THEN** the login is refused, no channel is reported, and the driver reports the end of the
  connection as a refused login

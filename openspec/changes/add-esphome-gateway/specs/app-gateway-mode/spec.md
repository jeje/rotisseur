# Spec Delta

## Purpose

Lets the Android app follow a cook through a gateway on the local network, with the same
notification and alerts as in direct mode.

## ADDED Requirements

### Requirement: Gateway discovery

The app SHALL find gateways on the local network without typing an address, and SHALL accept a
manual address as a fallback.

#### Scenario: Gateway announced on the network

- **GIVEN** a gateway announcing itself on the local network
- **WHEN** the person opens the source picker
- **THEN** the gateway is listed with its name

### Requirement: Event stream and MQTT sources

The app SHALL read gateway values from the web server event stream, or from an MQTT broker when
the person configures one.

#### Scenario: Event stream replay

- **GIVEN** a recorded event stream of a cook
- **WHEN** it is fed to the event-stream source
- **THEN** the app shows the same values as the direct-mode fixtures of that cook

### Requirement: No decoding in gateway mode

In gateway mode the app SHALL use the values it receives and SHALL NOT open a Bluetooth link to
the probe.

#### Scenario: Gateway mode with the charger in range

- **GIVEN** the app in gateway mode, near the charger
- **WHEN** a cook is followed
- **THEN** the app opens no Bluetooth connection

### Requirement: Same notification and alerts

Gateway mode SHALL drive the same ongoing notification and alerts as direct mode, and SHALL show
which source is in use.

#### Scenario: Target reached through the gateway

- **GIVEN** a recorded event stream reaching the target
- **WHEN** it is replayed
- **THEN** one target-reached alert is raised, as in direct mode

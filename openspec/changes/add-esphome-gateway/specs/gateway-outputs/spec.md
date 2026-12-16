# Spec Delta

## Purpose

Publishes probe values once to every consumer: a home-automation system, MQTT clients and apps on
the local network.

## ADDED Requirements

### Requirement: Values, not frames

Every output SHALL carry decoded values (temperatures, state, target, remaining and elapsed time,
battery, signal, link state), never raw frames.

#### Scenario: Remaining time published

- **GIVEN** fixture frames with a 16 min estimate
- **WHEN** they are published
- **THEN** each output carries a remaining time of 960 seconds

### Requirement: Three outputs

The component SHALL publish through the ESPHome native API, through MQTT when configured, and
through the web server event stream; each output SHALL work without the others.

#### Scenario: No MQTT broker

- **GIVEN** an example configuration without MQTT
- **WHEN** it is compiled and run against fixture frames
- **THEN** the native API and the event stream carry the values

### Requirement: Stable entity names

Entities SHALL follow one documented naming scheme per probe, so that dashboards and automations
survive updates.

#### Scenario: Upgrade keeps names

- **WHEN** the example configuration is compiled with two successive releases of the component
- **THEN** the list of entity identifiers is the same

### Requirement: Several followers at once

The gateway SHALL serve several clients following the same cook at the same time while holding a
single probe link.

#### Scenario: Two phones and a home-automation system

- **GIVEN** a gateway following a cook
- **WHEN** two event-stream clients and one native API client connect
- **THEN** all three receive every update, and the probe still sees one Bluetooth client

### Requirement: No secrets in the package

The example package SHALL contain no secret; it SHALL take the values it needs as substitutions
that the local configuration sets from its own secrets.

#### Scenario: Package audit

- **WHEN** the hygiene and secret scans run on `esphome/`
- **THEN** they find no credential, and the package uses no secret lookup

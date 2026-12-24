# Spec Delta

## ADDED Requirements

### Requirement: Supported chips

The gateway SHALL run, with the ESP-IDF framework, on the classic ESP32, the ESP32-S3, the
ESP32-C3 and the ESP32-C6, and SHALL refuse any other chip when the configuration is validated,
with an error that names the chips it supports.

#### Scenario: Each supported chip

- **GIVEN** the gateway added to an existing device
- **WHEN** it is compiled for a board of each supported chip
- **THEN** each build succeeds

#### Scenario: Chip without a build

- **GIVEN** a device configuration for a Bluetooth chip the gateway does not support, such as the
  ESP32-C2
- **WHEN** it is validated
- **THEN** it is refused with an error that names the supported chips

## MODIFIED Requirements

### Requirement: Configured address

When the configuration names a device address, the gateway SHALL monitor only that device. One
probe MAY go without an address; with several probes, the configuration SHALL name an address for
each, all different, and SHALL be refused otherwise. An empty address SHALL count as no address.

#### Scenario: Two chargers in reach

- **GIVEN** a configuration naming one synthetic device address, and the recorded advertising
  packet of a supported probe received from that address and from a second synthetic address
- **WHEN** both packets reach the gateway, the second one first
- **THEN** it monitors only the device at the configured address

#### Scenario: Several probes

- **GIVEN** a device configuration with two probes
- **WHEN** it is validated with an address for each, with one address missing, and with the same
  address twice
- **THEN** the first is accepted, and the other two are refused with an error that names
  `mac_address`

#### Scenario: Empty address

- **GIVEN** a device configuration whose probe has an empty address
- **WHEN** it is validated alone, and next to a second probe with an address
- **THEN** the first is accepted with no configured address, and the second is refused with an
  error that names `mac_address`

### Requirement: Coexistence with a Bluetooth proxy

The gateway SHALL run on a board that also runs the ESPHome Bluetooth proxy, each probe platform
taking one connection from the board's shared budget, which the component's README gives.

#### Scenario: Proxy and probe on one board

- **GIVEN** the gateway added to an existing device, with the Bluetooth proxy enabled
- **WHEN** it is compiled for a board of each supported chip, the M5Stack Atom Lite among them
- **THEN** each build succeeds, and the board's connection budget holds every proxy slot and one
  connection for the probe

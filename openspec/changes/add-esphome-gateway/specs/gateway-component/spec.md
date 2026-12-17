# Spec Delta

## Purpose

Reads supported probes from an ESP32 running ESPHome, read-only, and keeps the link alive through
a whole cook, next to other Bluetooth uses of the same board.

## ADDED Requirements

### Requirement: Same decoding as the app

The component SHALL decode probe frames with the implementation chosen in `add-core-library`,
checked against the same fixtures.

#### Scenario: Fixture suite on the gateway decoder

- **WHEN** the fixture suite runs against the gateway decoder
- **THEN** it produces the values expected for every fixture frame

### Requirement: Follows the claimed device from passive scans

The component SHALL hand each advertising packet the board receives to the core and follow the
device a driver claims, without needing a scan response, so that it works next to Bluetooth
proxies scanning passively. When the configuration names a device address, it SHALL follow only
that device.

#### Scenario: Advertising packet alone

- **GIVEN** the recorded advertising packet of a supported probe, without its scan response
- **WHEN** it reaches the component
- **THEN** the component connects to that device with the driver that claims it

#### Scenario: Unrelated devices

- **GIVEN** the synthetic advertisement of a device no driver supports
- **WHEN** it reaches the component
- **THEN** the component does not connect

#### Scenario: Configured address

- **GIVEN** a configuration naming one device address, and the recorded advertising packet of a
  supported probe received from that address and from a second, synthetic address
- **WHEN** both packets reach the component
- **THEN** it follows only the device at the configured address

### Requirement: Read-only link

The component SHALL only read characteristics and subscribe to notifications, and SHALL never
bond, so that the Thermomix keeps driving the cook.

#### Scenario: Connection audit

- **WHEN** the test lists every operation the component issues to a Thermomix Sensor charger
- **THEN** it finds only reads and notification subscriptions

### Requirement: Silent link recovered

When no frame arrives for 30 seconds while connected, the component SHALL drop the link and
connect again.

#### Scenario: Half-open link

- **GIVEN** a connected component on the test clock
- **WHEN** 31 seconds pass without a frame
- **THEN** the component disconnects and starts a new connection

### Requirement: Coexistence with a Bluetooth proxy

The component SHALL work on a board that also runs the ESPHome Bluetooth proxy, within the
board's shared connection budget, documented in the component's README.

#### Scenario: Proxy and probe on one board

- **GIVEN** the example configuration with the Bluetooth proxy enabled
- **WHEN** it is compiled for a classic ESP32
- **THEN** the build succeeds and the configuration reserves one connection for the probe

### Requirement: Link state exposed

The component SHALL expose whether the probe is connected, docked or lost, so consumers tell a
finished cook from a failure.

#### Scenario: Probe docked

- **GIVEN** the fixture sequence of the probe going back into its charger
- **WHEN** it is replayed through the component
- **THEN** the link state reads docked, not lost

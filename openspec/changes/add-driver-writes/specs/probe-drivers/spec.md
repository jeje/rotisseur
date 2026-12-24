# Spec Delta

## MODIFIED Requirements

### Requirement: Read-only connection

A driver SHALL only read characteristics, subscribe to notifications, and write the exact frames
that its probe's protocol document lists, and SHALL never request bonding. A probe that requires
a write SHALL bring it into its protocol document through its own change, with how it was learned
and its evidence.

#### Scenario: Connection script audit

- **WHEN** the test lists every operation in a driver's connection script
- **THEN** it finds only reads, notification subscriptions, and writes whose characteristic and
  bytes appear in the probe's documented frames

#### Scenario: Read-only probe

- **WHEN** the test lists the Thermomix Sensor driver's connection script
- **THEN** it finds no write

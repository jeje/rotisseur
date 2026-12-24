# Spec Delta

## MODIFIED Requirements

### Requirement: Bindings name no probe

The bindings SHALL reach the drivers only through the core's registry, SHALL offer no way to
request bonding, and SHALL offer no write other than the fixed bytes a driver's connection script
carries, so that adding a driver changes neither the bindings nor the clients' code that uses them.

#### Scenario: Dependencies of the bindings

- **WHEN** the test lists what the bindings depend on
- **THEN** they reach drivers only through the core's registry, never a driver directly

#### Scenario: Operations a client can be asked to perform

- **WHEN** the test lists the kinds of connection script operation the bindings can express
- **THEN** it finds only reads, notification subscriptions, and writes of bytes the driver's
  connection script carries, the same bytes as in the core

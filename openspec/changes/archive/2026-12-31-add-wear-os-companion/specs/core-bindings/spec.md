# Spec Delta

## MODIFIED Requirements

### Requirement: Same probe listing as the core

The bindings SHALL give a client the core's probe listing: the address key of an address, the
probe labels of a list of driver keys, the short label of a probe label, the scan signal level of a
signal strength, and the presence of a saved probe, each equal to what the core returns. The
presence SHALL take its times from the client, on the wall clock in milliseconds since the Unix
epoch, since a last-seen time outlives the app's process; the bindings still read no clock of their
own.

#### Scenario: Same listing as the core

- **GIVEN** made-up addresses in both cases, lists of driver keys with registered and unknown keys,
  probe labels with and without a number for registered and unknown keys, signal strengths either
  side of each threshold, and last-seen times either side of the nearby window
- **WHEN** each is passed to the bindings and to the core
- **THEN** both return the same address keys, labels, short labels, signal levels and presences

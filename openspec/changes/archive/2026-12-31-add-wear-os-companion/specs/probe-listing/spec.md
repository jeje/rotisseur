# Spec Delta

## ADDED Requirements

### Requirement: Short labels

Each driver SHALL carry a short name, the word a person knows its probe by, for a narrow screen
such as a watch's; a driver without a shorter one gives its display name. The core SHALL turn a
probe label and its driver key into its short label: the short name in place of the display name,
the number kept. A label that is not its driver's display name, alone or followed by its number,
or whose key no registered driver has, SHALL stay as it is.

#### Scenario: Second probe of a type

- **GIVEN** the key of a registered driver, with its display name followed by " (2)", then with its
  display name alone
- **WHEN** their short labels are asked
- **THEN** the first is the driver's short name followed by " (2)", and the second the short name
  alone

#### Scenario: Label without the driver's name

- **GIVEN** the key of a registered driver with its display name run on into a longer word, then
  a number, and a key that no registered driver has with its probe label
- **WHEN** their short labels are asked
- **THEN** each is its label, unchanged

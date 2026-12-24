# Spec Delta

## ADDED Requirements

### Requirement: Frame contents named

Each driver SHALL name what each characteristic it decodes carries, as one of temperatures, cook
status, cook setup or battery, and SHALL name nothing for a characteristic it does not decode, so
that the core counts rejected frames by content without knowing the probe.

#### Scenario: Characteristics of the connection script

- **WHEN** the test lists every characteristic in a driver's connection script
- **THEN** the driver names a content for each of them

#### Scenario: Characteristic not decoded

- **WHEN** the driver is asked for the content of a characteristic outside its connection script
- **THEN** it names none

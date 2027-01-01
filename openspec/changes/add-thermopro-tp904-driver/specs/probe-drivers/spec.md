# Spec Delta

## MODIFIED Requirements

### Requirement: Frame contents named

Each driver SHALL name what each characteristic it decodes carries, as one of temperatures, cook
status, cook setup or battery, and SHALL name nothing for a characteristic it does not decode, so
that the core counts rejected frames by content without knowing the probe. A characteristic the
connection script only writes to carries no frame, and has no content.

#### Scenario: Characteristics of the connection script

- **WHEN** the test lists every characteristic that a driver's connection script reads or
  subscribes to
- **THEN** the driver names a content for each of them

#### Scenario: Characteristic only written to

- **WHEN** the driver is asked for the content of a characteristic its connection script only
  writes to, such as the TP904's COMMAND
- **THEN** it names none

#### Scenario: Characteristic not decoded

- **WHEN** the driver is asked for the content of a characteristic outside its connection script
- **THEN** it names none

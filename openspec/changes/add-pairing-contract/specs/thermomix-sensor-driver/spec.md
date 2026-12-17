# Spec Delta

## MODIFIED Requirements

### Requirement: Charger discovery

The driver SHALL recognise the charger by the service it advertises in its advertising packet
(`docs/PROTOCOL.md` § 2). Its name, sent only in the scan response, SHALL NOT be a discovery
criterion.

#### Scenario: Charger advertising

- **GIVEN** the recorded charger advertisement, advertising packet and scan response, with its
  unit identifier masked
- **WHEN** the discovery filter is applied
- **THEN** the Thermomix Sensor driver claims it

#### Scenario: Charger advertising packet alone

- **GIVEN** the charger's recorded advertising packet, without its scan response
- **WHEN** the discovery filter is applied
- **THEN** the Thermomix Sensor driver claims it

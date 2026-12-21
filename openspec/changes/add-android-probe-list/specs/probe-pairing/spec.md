# Spec Delta

## ADDED Requirements

### Requirement: List of saved probes

The app SHALL list saved probes under their probe labels, SHALL let the person forget one from the
list after confirming, and SHALL lead from the list to the first-run wizard to pair another. Once
the last probe is forgotten, the app SHALL say that no probe is saved and offer to pair one.

#### Scenario: Two probes of the same type

- **GIVEN** two saved probes of the same driver
- **WHEN** the list shows
- **THEN** they are listed under their numbered probe labels, as the core gives them

#### Scenario: Last probe forgotten

- **GIVEN** a single saved probe
- **WHEN** the person forgets it
- **THEN** the app says that no probe is saved and offers to pair one, without showing the
  first-run wizard again

### Requirement: Presence of saved probes

The list of saved probes SHALL show each probe nearby or with its last-seen time, as the core
infers its presence, without connecting to it. While the list shows, the app SHALL scan, and update
the last-seen time of each saved probe that the scan hears. The app SHALL stop that scan and start
it again every 4 minutes, before Android slows down a scan that lasts longer than its scan timeout,
so that a probe in reach stays nearby.

#### Scenario: Saved probe heard by the list's scan

- **GIVEN** a saved probe last heard at time T, on a deterministic clock
- **WHEN** the list's scan receives its advertisement at T + 10 min
- **THEN** its last-seen time becomes T + 10 min, and it is shown nearby

#### Scenario: List's scan restarted

- **GIVEN** the list showing, its scan started at time T, on a deterministic clock
- **WHEN** the clock reaches T + 4 min, then T + 8 min
- **THEN** the app stops the scan and starts it again each time

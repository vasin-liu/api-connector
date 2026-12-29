## ADDED Requirements

### Requirement: signed-query-binding
Web SHALL derive signed GET query names from a trusted profile and reject collisions before serving requests.

#### Scenario: Renamed query fields
- **WHEN** a second profile declares distinct key, timestamp and digest names
- **THEN** sign the original values in key order using those names and exclude the digest

#### Scenario: Invalid alias
- **WHEN** a business parameter collides with an authentication name
- **THEN** reject the catalog at startup

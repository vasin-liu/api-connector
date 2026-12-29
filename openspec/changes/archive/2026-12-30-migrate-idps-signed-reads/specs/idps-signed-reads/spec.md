## ADDED Requirements

### Requirement: idps-signed-reads
Web SHALL authenticate single-request IDPS reads with the legacy canonical query and signed headers.

#### Scenario: Encoded parameters
- **WHEN** a query contains reserved characters
- **THEN** sign sorted RFC3986 components once and send the same values

#### Scenario: Failure
- **WHEN** success is false
- **THEN** return business failure without replay

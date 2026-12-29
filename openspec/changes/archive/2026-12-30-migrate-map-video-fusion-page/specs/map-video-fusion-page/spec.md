## ADDED Requirements

### Requirement: Video fusion query
Web SHALL forward only nonempty declared filters and preserve the returned page.

#### Scenario: Valid response
- **WHEN** the map service returns status 200 and records
- **THEN** preserve pagination and nested fusion parameters

#### Scenario: Bad records
- **WHEN** a successful page lacks records
- **THEN** fail explicitly

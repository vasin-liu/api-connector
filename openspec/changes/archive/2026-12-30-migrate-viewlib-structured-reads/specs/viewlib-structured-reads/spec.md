## ADDED Requirements

### Requirement: Structured archive reads
Web SHALL send projected requests to fixed archive endpoints without forwarding inbound credentials.

#### Scenario: Successful response
- **WHEN** StatusCode is 200 with a valid Data payload
- **THEN** return the corresponding typed list or count with legacy field names

#### Scenario: Missing data
- **WHEN** Data is missing on success
- **THEN** fail without returning a fabricated zero or empty page

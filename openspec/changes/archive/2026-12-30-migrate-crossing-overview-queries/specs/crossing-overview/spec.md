## ADDED Requirements

### Requirement: crossing-overview
Web SHALL map eleven crossing overview routes to the existing upstream GET or POST contract.

#### Scenario: Query conversion
- **WHEN** a caller supplies optional filters
- **THEN** forward declared nonempty filters once without credentials

#### Scenario: Invalid page
- **WHEN** a required page number is missing
- **THEN** reject the request before any outbound call

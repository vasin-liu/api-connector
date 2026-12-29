## ADDED Requirements

### Requirement: Virtual parking list
Web SHALL sign a fixed GET with an empty parameter set.

#### Scenario: Parking data
- **WHEN** IDPS returns a successful list
- **THEN** return parkId, parkName, parkPeroid and parkDays

#### Scenario: Upstream failure
- **WHEN** IDPS rejects the query
- **THEN** return a failure without fabricating an empty list

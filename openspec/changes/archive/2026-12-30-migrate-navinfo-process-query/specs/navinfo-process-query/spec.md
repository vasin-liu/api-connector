## ADDED Requirements

### Requirement: Process list
Web SHALL issue a single GET to the configured service origin using only declared filters.

#### Scenario: Valid query
- **WHEN** the caller posts valid calendar dates
- **THEN** return total and datas with geometry objects

#### Scenario: Invalid date
- **WHEN** a date is invalid
- **THEN** reject the request before dispatch

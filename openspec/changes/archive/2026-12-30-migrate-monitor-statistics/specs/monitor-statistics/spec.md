## ADDED Requirements

### Requirement: Monitor statistics
Web SHALL map the three JSON requests to the fixed statistics endpoints and preserve StatusCode, OpDesc and Data.

#### Scenario: Filter and encode
- **WHEN** a caller supplies statistics filters without a category
- **THEN** apply the configured category and encode only declared fields once

#### Scenario: Invalid numeric input
- **WHEN** a declared integer cannot be parsed
- **THEN** reject before sending the request

## ADDED Requirements

### Requirement: Single violation report
Web SHALL send a single projected report to the configured Dike endpoint.

#### Scenario: Required fields supplied
- **WHEN** an authorized caller sends a complete event
- **THEN** apply vendor field names and return no business data on success

#### Scenario: Uncertain write
- **WHEN** the server closes the connection without a result
- **THEN** fail without repeating the request

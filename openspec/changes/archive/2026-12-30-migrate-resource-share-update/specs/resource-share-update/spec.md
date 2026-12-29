## ADDED Requirements

### Requirement: Single share update
Web SHALL issue at most one resource sharing update with only declared fields.

#### Scenario: Explicit status
- **WHEN** the platform returns a valid statusCode
- **THEN** return true only for 200 and false for an explicit rejection

#### Scenario: Unknown outcome
- **WHEN** the transport fails or the response lacks a valid status
- **THEN** fail without retry

## ADDED Requirements

### Requirement: UTCS strategic cycle projection
Web SHALL post the requested sites and time window once and map phase metrics.

#### Scenario: Stage end
- **WHEN** a row contains stageJssj
- **THEN** derive statTime from the local date and time

#### Scenario: Malformed time
- **WHEN** a supplied stage date is invalid
- **THEN** fail without returning partial data

## ADDED Requirements

### Requirement: signal-optimization
Web SHALL bind seven signal operations, keeping site application independently disabled and non-replayable.

#### Scenario: Optimize
- **WHEN** the vendor sends a successful list
- **THEN** generate one sequence per item and preserve the business code

#### Scenario: Apply
- **WHEN** the write instance is enabled and the request is authorized
- **THEN** send one POST with the approved siteCodes field and never replay

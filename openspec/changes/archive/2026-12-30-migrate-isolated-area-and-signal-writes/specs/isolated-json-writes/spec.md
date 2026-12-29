## ADDED Requirements

### Requirement: Isolated JSON writes
Web SHALL authorize the area and signal writes independently and never replay an ambiguous result.

#### Scenario: Missing subject
- **WHEN** a caller omits subjectId on area creation
- **THEN** use the legacy subject default

#### Scenario: Flag response
- **WHEN** the signal response has a false flag
- **THEN** return the successful Chinese flag label

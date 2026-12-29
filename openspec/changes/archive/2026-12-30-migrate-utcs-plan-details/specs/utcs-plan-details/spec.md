## ADDED Requirements

### Requirement: UTCS plan composition
Web SHALL combine plan and stage reads for the same site.

#### Scenario: Both reads succeed
- **WHEN** an authorized xinKong request identifies one site
- **THEN** return projected plans and one phase per lane in source order

#### Scenario: Missing stage data
- **WHEN** the second read fails or lacks its lane collection
- **THEN** fail the whole operation without replay

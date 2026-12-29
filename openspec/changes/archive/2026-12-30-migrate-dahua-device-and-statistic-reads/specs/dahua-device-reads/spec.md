## ADDED Requirements

### Requirement: Device and statistic reads
Web SHALL map the seven fixed operations and filter nested records before returning a response.

#### Scenario: Sensitive device fields
- **WHEN** an upstream device contains a password
- **THEN** remove it from the returned DTO along with undeclared fields

#### Scenario: Tree
- **WHEN** device nodes contain children
- **THEN** recursively project the same declared fields at every level

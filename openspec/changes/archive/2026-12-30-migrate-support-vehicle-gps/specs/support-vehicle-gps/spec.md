## ADDED Requirements

### Requirement: Protected GPS query
Web SHALL bind plateNo to an authenticated read and keep vendor credentials internal.

#### Scenario: First read
- **WHEN** an authorized caller supplies a plate number
- **THEN** authenticate internally before transmitting a signed JSON query and return projected GPS records

#### Scenario: Invalid grant or query
- **WHEN** authentication fails or the vendor returns malformed data
- **THEN** fail without synthesizing an empty list or exposing secrets

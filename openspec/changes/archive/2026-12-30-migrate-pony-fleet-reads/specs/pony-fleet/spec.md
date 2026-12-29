## ADDED Requirements

### Requirement: Fleet reads
The service SHALL authenticate before GET requests and keep credentials and tokens internal.

#### Scenario: Valid read
- **WHEN** an authorized caller requests fleet data
- **THEN** send the token only to the approved business path and reuse the unexpired session

#### Scenario: Rejected login
- **WHEN** the vendor returns no token
- **THEN** fail without sending a data request

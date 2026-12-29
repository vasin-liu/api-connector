## ADDED Requirements

### Requirement: Signed read batch
Web SHALL preserve legacy POST paths, project DTO fields and authenticate each upstream GET with server credentials.

#### Scenario: Valid query
- **WHEN** a caller submits a supported JSON query with a valid token
- **THEN** send one signed GET and map code 0 to business success and other codes to failure

#### Scenario: Isolation
- **WHEN** the instance is disabled or the caller is unauthorized
- **THEN** no vendor request is sent

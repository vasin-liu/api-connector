## ADDED Requirements

### Requirement: Goldmsg page query
Web SHALL authenticate with the deployment ticket and keep the session token internal.

#### Scenario: Valid page
- **WHEN** an authorized caller supplies a zero-based page and a millisecond time window
- **THEN** query the fixed file endpoint with a single encoded token and return projected records

#### Scenario: Bad grant
- **WHEN** a token is missing or expired
- **THEN** fail without sending the business request

## ADDED Requirements

### Requirement: Directory queries
Web SHALL isolate Basic login credentials from Bearer directory reads and preserve full and incremental request fields.

#### Scenario: Successful read
- **WHEN** the caller queries organizations or users
- **THEN** reuse a valid session and map payload data and metadata to list and total

#### Scenario: Rejected login
- **WHEN** the login response has no valid token
- **THEN** send no business request and reveal no credentials

## ADDED Requirements

### Requirement: Per-request user lookup
Web SHALL bind the caller-supplied subject token only to the configured user lookup and return projected user fields.

#### Scenario: Version-specific authentication
- **WHEN** the deployment selects v1.2 or v2
- **THEN** use the corresponding signature, timestamp unit and nonce length

#### Scenario: Nested failure
- **WHEN** the inner envelope reports failure
- **THEN** fail without exposing user details or tokens

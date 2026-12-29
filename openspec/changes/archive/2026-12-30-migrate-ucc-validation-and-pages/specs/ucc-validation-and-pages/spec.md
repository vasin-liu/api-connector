## ADDED Requirements

### Requirement: UCC reads
Web SHALL validate the supplied subject token without returning any vendor token and map UCC directory pages.

#### Scenario: Token validation
- **WHEN** UCC accepts a validation form
- **THEN** return only boolean true

#### Scenario: Page
- **WHEN** a successful page contains rows and metadata
- **THEN** map start to current and project the expected fields

#### Scenario: Rejection
- **WHEN** the vendor rejects a request
- **THEN** report a failure without exposing its raw response

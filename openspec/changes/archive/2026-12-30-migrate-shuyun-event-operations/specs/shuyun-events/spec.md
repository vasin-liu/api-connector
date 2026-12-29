## ADDED Requirements

### Requirement: Signed events
The service SHALL sign event queries and isolated completion requests with deployment credentials and fresh timestamp and nonce.

#### Scenario: Page
- **WHEN** the caller posts a filter without paging fields
- **THEN** request page 1 of size 10 and translate nested records and total

#### Scenario: Failed completion
- **WHEN** the upstream returns 503 for a completion
- **THEN** fail without replaying or returning credentials

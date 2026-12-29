## ADDED Requirements

### Requirement: unify-signal-reads
Web SHALL translate six legacy signal reads into vendor JSON POST operations.

#### Scenario: Site phase
- **WHEN** the site code is supplied as a path parameter
- **THEN** send it as siteCode without passing through other inputs

#### Scenario: Empty route
- **WHEN** route coordinates are empty
- **THEN** return local success without a vendor call

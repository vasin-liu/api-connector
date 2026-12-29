## ADDED Requirements

### Requirement: Local Huawei source list
Web SHALL expose only ordered source identifiers to authorized readers without network access.

#### Scenario: Configured sources
- **WHEN** a reader requests GET /huawei/getCode3rdList
- **THEN** return the configured codes as a bare JSON array

#### Scenario: Missing configuration
- **WHEN** enabled without a valid list or reader token
- **THEN** refuse startup

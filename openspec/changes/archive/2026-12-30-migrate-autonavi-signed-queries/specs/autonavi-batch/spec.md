## ADDED Requirements

### Requirement: autonavi-batch
Web SHALL preserve the 17 AutoNavi POST paths and issue one signed GET per accepted request.

#### Scenario: List
- **WHEN** the upstream returns code zero
- **THEN** return the projected list in the legacy success envelope

#### Scenario: Page
- **WHEN** current or size is absent or nonpositive
- **THEN** use defaults 1 and 10 respectively and preserve totalPage as total

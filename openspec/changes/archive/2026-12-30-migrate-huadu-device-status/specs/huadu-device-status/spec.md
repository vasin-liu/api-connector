## ADDED Requirements

### Requirement: Huadu device status
Web SHALL forward projected page filters with the transaction envelope and preserve the vendor result code.

#### Scenario: Nonpositive pagination
- **WHEN** current or size is nonpositive
- **THEN** use the corresponding legacy default of 1 or 10

#### Scenario: Missing successful list
- **WHEN** the upstream indicates success without data
- **THEN** fail explicitly

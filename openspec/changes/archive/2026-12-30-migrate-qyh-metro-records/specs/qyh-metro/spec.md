## ADDED Requirements

### Requirement: Signed metro records
Web SHALL sign one GET with server credentials and return only declared station fields.

#### Scenario: Missing time arguments
- **WHEN** both times are blank
- **THEN** use the interval from 40 to 30 minutes before the same instant in Shanghai

#### Scenario: Empty list
- **WHEN** the upstream reports success without records
- **THEN** return the legacy failure envelope rather than a successful empty page

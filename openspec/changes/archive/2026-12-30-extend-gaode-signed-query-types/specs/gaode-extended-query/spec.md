## ADDED Requirements

### Requirement: gaode-extended-query
Web SHALL preserve typed signed query values, nested response fields and four legacy POST paths.

#### Scenario: String array
- **WHEN** the caller supplies objIds
- **THEN** sign and forward the same compact JSON array

#### Scenario: Missing type
- **WHEN** the coordinates result omits type
- **THEN** return type 2

## ADDED Requirements

### Requirement: idps-congestion-details
Web SHALL preserve the upstream failure code for the signed congestion detail query.

#### Scenario: Failed query
- **WHEN** success is false with a numeric vendor code
- **THEN** return that code without disclosing upstream data

#### Scenario: Successful query
- **WHEN** all four parameters are provided
- **THEN** sign sorted parameters and return only the five detail fields

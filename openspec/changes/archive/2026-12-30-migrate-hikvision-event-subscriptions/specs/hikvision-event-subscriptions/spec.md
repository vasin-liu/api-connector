## ADDED Requirements

### Requirement: Isolated subscription mutations
Web SHALL require independent activation of subscription and cancellation, sign each accepted POST and attempt each mutation at most once.

#### Scenario: Invalid target or event list
- **WHEN** the supplied callback differs from the configured destination or event types are missing or empty
- **THEN** reject the mutation before any vendor call

#### Scenario: Successful submission
- **WHEN** the signed operation returns code zero
- **THEN** return the success envelope with boolean true irrespective of vendor data

#### Scenario: Business rejection
- **WHEN** a nonzero vendor status is received
- **THEN** return code 500 with boolean false and omit vendor diagnostics

#### Scenario: Unknown outcome
- **WHEN** the upstream times out or disconnects
- **THEN** report a gateway failure without repeating the write

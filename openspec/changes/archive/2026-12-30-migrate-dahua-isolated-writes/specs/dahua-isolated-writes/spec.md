## ADDED Requirements

### Requirement: Isolated vehicle mutations
The host SHALL send each authorized mutation at most once to its fixed endpoint after authentication.

#### Scenario: Ambiguous outcome
- **WHEN** the vendor times out or responds with 401 or 503
- **THEN** report failure without replay

#### Scenario: Invalid removal
- **WHEN** the record ID list is empty
- **THEN** reject before login or dispatch

#### Scenario: Business rejection
- **WHEN** a deletion returns a nonzero code
- **THEN** report the vendor failure without a true result

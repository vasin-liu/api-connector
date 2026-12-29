## ADDED Requirements

### Requirement: Local liveness
The host SHALL answer GET /healthz independently of enabled vendor profiles.

#### Scenario: Disabled vendors
- **WHEN** an unauthenticated liveness probe arrives with all vendors disabled
- **THEN** return a successful timestamped envelope with no data or vendor request

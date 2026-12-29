## ADDED Requirements

### Requirement: Signed terminal screenshot lookup
The web host SHALL isolate the terminal screenshot route, issue at most one signed vendor call and only return a valid decoded HTTP(S) address on success.

#### Scenario: Gateway rejection
- **WHEN** the caller lacks authorization or omits an SDK request field
- **THEN** do not send any vendor request

#### Scenario: Decoded address
- **WHEN** the authorized query receives a successful proxy address with one Base64 i parameter
- **THEN** return its decoded URL without following it or recording it

#### Scenario: Failed query
- **WHEN** the vendor fails, returns malformed data or echoes signing secrets
- **THEN** return a failure without leaking vendor data or retrying

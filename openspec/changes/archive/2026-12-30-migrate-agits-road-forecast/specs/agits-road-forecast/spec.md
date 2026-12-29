## ADDED Requirements

### Requirement: Road forecast grant
Web SHALL obtain a client credentials grant internally and query the fixed forecast endpoint.

#### Scenario: Authorized read
- **WHEN** a valid forecast request arrives
- **THEN** encode supported fields once and use the cached bearer until sixty seconds before expiry

#### Scenario: Invalid grant
- **WHEN** the grant lacks a usable lifetime or token
- **THEN** fail without sending a forecast request

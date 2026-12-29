## ADDED Requirements

### Requirement: meiya-resources
Web SHALL use a trusted login origin and fixed resource paths and keep session material private.

#### Scenario: Resource query
- **WHEN** an authorized caller requests a resource
- **THEN** send the legacy token and task headers only to the business endpoint and map the result

#### Scenario: Token rejection
- **WHEN** login fails
- **THEN** send no business request and expose no credentials

## ADDED Requirements

### Requirement: UTCS site reads
Web SHALL bind the static lane parameter or xinKong schedule request to a fixed UTCS endpoint.

#### Scenario: Schedule request
- **WHEN** an authorized caller requests lanes, adjacent roads or a site page with xinKong
- **THEN** send only the upstream fields once and project the corresponding records or page

#### Scenario: Unsupported dispatch
- **WHEN** another code is supplied
- **THEN** reject before contacting UTCS

#### Scenario: Missing data
- **WHEN** a successful reply lacks the expected collection or page
- **THEN** fail explicitly

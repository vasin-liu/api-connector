## ADDED Requirements

### Requirement: CETC event submission
Web SHALL encrypt the projected event using the deployment secret and send a single data envelope.

#### Scenario: Valid event
- **WHEN** seven required fields are present
- **THEN** submit one encrypted event and return the normalized code and message

#### Scenario: Unknown outcome
- **WHEN** the connection drops after sending
- **THEN** report failure without replay

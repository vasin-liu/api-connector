## ADDED Requirements

### Requirement: Single text embedding
Web SHALL use the deployment model and return only the first nonempty finite numeric vector from the first record.

#### Scenario: Valid request
- **WHEN** an authorized caller posts text in data to /embedding/v1/embeddings
- **THEN** send input and the configured model once and return the first embedding

#### Scenario: Invalid response
- **WHEN** the first vector is missing or malformed
- **THEN** fail without replay

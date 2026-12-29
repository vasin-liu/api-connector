## ADDED Requirements

### Requirement: Guangzhou parking reads
Web SHALL build the route-specific nested envelope from trusted service settings.

#### Scenario: Missing pagination
- **WHEN** the caller omits pagination
- **THEN** use page one and size 100000 for road lists or 100 for games parking

#### Scenario: Invalid response
- **WHEN** a reply lacks the list or echoes a credential
- **THEN** fail without returning partial records or secrets

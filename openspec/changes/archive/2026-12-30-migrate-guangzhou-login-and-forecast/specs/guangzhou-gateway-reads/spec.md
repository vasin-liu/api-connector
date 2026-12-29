## ADDED Requirements

### Requirement: Guangzhou gateway responses
Web SHALL isolate gateway credentials and project the legacy response.

#### Scenario: Parking login
- **WHEN** a valid token and lifetime are returned
- **THEN** return only a boolean success value

#### Scenario: Forecast
- **WHEN** a valid forecast is returned
- **THEN** select F12 through hour 12 in Shanghai and L12 thereafter and apply request filters

#### Scenario: Malformed XML
- **WHEN** XML contains a DTD or lacks valid content
- **THEN** reject the reply without resolving external entities

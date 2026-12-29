## ADDED Requirements

### Requirement: Netplatform playback lookup
Web SHALL send only the required path segments to the configured origin and return streamUrl on success.

#### Scenario: History
- **WHEN** a device and time window are supplied
- **THEN** issue one playback lookup using the fixed platform prefix

#### Scenario: Invalid address
- **WHEN** the platform returns no URL or embeds user information
- **THEN** return failure without forwarding that address

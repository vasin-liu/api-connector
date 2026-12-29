## ADDED Requirements

### Requirement: Map reads
Web SHALL isolate open-platform credentials and support the legacy signed event and compressed traffic routes.

#### Scenario: Platform query
- **WHEN** a caller requests POIs or traffic within a rectangle
- **THEN** send only declared GET parameters and the configured access key to the fixed endpoint

#### Scenario: Road state
- **WHEN** the upstream returns a GZIP response
- **THEN** decompress at most 32 MiB and validate the expected result list before returning it

#### Scenario: Invalid state payload
- **WHEN** the vendor returns a JSON error or invalid compressed bytes
- **THEN** return a gateway failure without replay or secret disclosure

#### Scenario: Traffic events
- **WHEN** a traffic event contains a known type
- **THEN** replace the display label using the legacy mapping

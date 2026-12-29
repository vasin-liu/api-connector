## ADDED Requirements

### Requirement: Signed map reads
Web SHALL use the configured signing keys and fixed endpoints for the three projected POST reads and the congestion replay GET.

#### Scenario: Signed body
- **WHEN** an authorized caller requests real-time congestion, congestion history or city traffic flow
- **THEN** sign only clientKey and timestamp, forward a projected JSON body and exclude caller credentials

#### Scenario: Replay
- **WHEN** congestion replay is requested
- **THEN** sign the projected query from data and send a GET

#### Scenario: Malformed body
- **WHEN** a numeric request field contains an object
- **THEN** reject the input without contacting the vendor

#### Scenario: Upstream error
- **WHEN** the upstream congestion operation fails
- **THEN** return an error without returning stale records

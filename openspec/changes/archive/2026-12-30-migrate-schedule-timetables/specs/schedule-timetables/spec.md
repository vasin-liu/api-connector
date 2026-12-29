## ADDED Requirements

### Requirement: Schedule dispatch
Web SHALL dispatch the authorized schedule query only to a configured source.

#### Scenario: UTCS day plan
- **WHEN** xinKong returns a day plan
- **THEN** map its schedule type and split each time interval

#### Scenario: Weekly alternatives
- **WHEN** yunChuang returns multiple entries for a weekday
- **THEN** sort by start time and wrap the final interval to the first start

#### Scenario: Unknown source
- **WHEN** the source is unknown or unavailable
- **THEN** do not contact another source

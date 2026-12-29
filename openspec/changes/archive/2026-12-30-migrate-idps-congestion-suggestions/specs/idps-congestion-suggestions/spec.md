## ADDED Requirements

### Requirement: idps-congestion-suggestions
Web SHALL return a page for paged requests and aggregate complete results for the legacy unpaged request.

#### Scenario: No pagination
- **WHEN** both page arguments are absent
- **THEN** sign each page independently and concatenate rows until the total is reached

#### Scenario: Single page
- **WHEN** the caller supplies page and page_size
- **THEN** preserve page metadata and send one request

#### Scenario: Intermediate failure
- **WHEN** a later page fails
- **THEN** discard accumulated rows and return the failure

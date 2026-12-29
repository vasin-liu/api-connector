## ADDED Requirements

### Requirement: gci-paged-queries
Web SHALL bind each GCI route to a trusted dataset and credential scope and return legacy page envelopes.

#### Scenario: Read a page
- **WHEN** a caller supplies filters and pagination with a valid token
- **THEN** issue one JSON POST and return records with the requested page and countTotal

#### Scenario: Vendor rejection
- **WHEN** the vendor reports a nonzero retCode
- **THEN** return business failure with that code as the message and no records

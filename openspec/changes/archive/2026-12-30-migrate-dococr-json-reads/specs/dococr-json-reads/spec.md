## ADDED Requirements

### Requirement: Document conversion
Web SHALL send a single projected JSON request and return only Markdown content.

#### Scenario: Allowed source
- **WHEN** a caller supplies an allowed file URL or Base64 file
- **THEN** use the corresponding fixed endpoint and preserve the returned text

#### Scenario: Unsafe file source
- **WHEN** the file origin is unconfigured or a filename contains a path
- **THEN** reject before sending the document

#### Scenario: Missing Markdown
- **WHEN** mdContent is absent
- **THEN** return an explicit failure

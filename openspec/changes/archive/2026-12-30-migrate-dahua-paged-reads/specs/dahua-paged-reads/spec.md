## ADDED Requirements

### Requirement: Paged reads
Web SHALL map vehicle page and pageSize to the approved query and body locations and preserve event pageNum.

#### Scenario: Default paging
- **WHEN** the caller omits both vehicle arguments
- **THEN** use page 1 and size 20, with no URL paging for speed records

#### Scenario: Encoded image list
- **WHEN** a motor record contains a JSON string imageList
- **THEN** decode and filter image metadata without fetching images

## ADDED Requirements

### Requirement: Parking read bindings
Web SHALL bind trusted app credentials and generated request metadata to the two fixed parking queries.

#### Scenario: Vehicle records
- **WHEN** the time interval is valid and maxNum is absent
- **THEN** issue one signed POST for page 1 of size 1000 and decode the nested data string

#### Scenario: Unsafe response
- **WHEN** a vendor echoes the body signature or returns malformed data
- **THEN** reject the response without disclosing authentication material

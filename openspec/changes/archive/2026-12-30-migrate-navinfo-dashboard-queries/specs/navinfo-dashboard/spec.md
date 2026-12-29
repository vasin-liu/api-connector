## ADDED Requirements

### Requirement: navinfo-dashboard
Web SHALL expose five Navinfo GET queries using the original paths and boolean result contract.

#### Scenario: Jam detail
- **WHEN** areaID is provided and page arguments are omitted
- **THEN** send areaId with pageNum 1 and pageSize 1000 and return result.list

#### Scenario: Missing required parameter
- **WHEN** the caller omits a required input
- **THEN** reject it without contacting the vendor

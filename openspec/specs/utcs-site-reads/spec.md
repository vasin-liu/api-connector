# utcs-site-reads Specification

## Purpose

信控车道、相邻路口和路口分页已有生产调用。

固定源站，校验分发码，映射 crossId 为 siteCode。仅分页透传 obj 对象，车道及道路按 DTO 投影。

## Requirements

### Requirement: UTCS site reads
Web SHALL bind the static lane parameter or xinKong schedule request to a fixed UTCS endpoint.

#### Scenario: Schedule request
- **WHEN** an authorized caller requests lanes, adjacent roads or a site page with xinKong
- **THEN** send only the upstream fields once and project the corresponding records or page

#### Scenario: Unsupported dispatch
- **WHEN** another code is supplied
- **THEN** reject before contacting UTCS

#### Scenario: Missing data
- **WHEN** a successful reply lacks the expected collection or page
- **THEN** fail explicitly

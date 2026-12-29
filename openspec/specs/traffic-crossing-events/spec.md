# traffic-crossing-events Specification

## Purpose

旧 TrafficCrossingController 与概览共用 BigDataClient，三条事件查询的入口参数和响应 DTO 仍有差异。

## Requirements

### Requirement: Traffic crossing events
Web SHALL protect all three event reads, rename crossingCode to crossingId, preserve nested event statistics and map the latest event page.

#### Scenario: Filtered reads
- **WHEN** an authorized caller selects a crossing
- **THEN** send only crossingId and declared paging values to the fixed GET endpoint

#### Scenario: Failure
- **WHEN** the provider returns a non-success StatusCode
- **THEN** preserve the failure without returning a successful empty page

#### Scenario: Unauthorized
- **WHEN** the gateway token is invalid
- **THEN** reject the request without contacting the provider

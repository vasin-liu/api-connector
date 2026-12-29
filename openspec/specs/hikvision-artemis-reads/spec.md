# hikvision-artemis-reads Specification

## Purpose

海康资源、监控点、在线编码设备、发布终端和订阅信息查询使用同一签名协议。现有车位查询未覆盖分页和按设备类型转换。

## Requirements

### Requirement: Signed device reads
Web SHALL expose the seven read-only Artemis operations under a separately disabled instance and sign the exact filtered body.

#### Scenario: Caller rejected
- **WHEN** a caller presents an invalid gateway token or unknown device type
- **THEN** no vendor request is sent

#### Scenario: Resource selection
- **WHEN** camera or guideLed is requested
- **THEN** return only fields of the selected DTO with timestamps in Asia/Shanghai

#### Scenario: Page response
- **WHEN** a page contains list, total, pageNo and pageSize
- **THEN** return records, total, current, size and the ceiling of total divided by size

#### Scenario: Subscription view
- **WHEN** an authorized caller views subscriptions without a body
- **THEN** send a signed empty object to the fixed view endpoint

#### Scenario: Failure
- **WHEN** upstream rejects a request or returns an invalid page
- **THEN** return failure without leaking signing material or replaying the request

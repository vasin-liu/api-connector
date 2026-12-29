# monitor-statistics Specification

## Purpose

旧大数据监控入口需要 JSON 转表单和查询。

按请求 DTO 白名单读取标量，缺省 catId 取实例设置。排行用 GET，其余 POST form。响应按 JsonProperty 保留字段。

## Requirements

### Requirement: Monitor statistics
Web SHALL map the three JSON requests to the fixed statistics endpoints and preserve StatusCode, OpDesc and Data.

#### Scenario: Filter and encode
- **WHEN** a caller supplies statistics filters without a category
- **THEN** apply the configured category and encode only declared fields once

#### Scenario: Invalid numeric input
- **WHEN** a declared integer cannot be parsed
- **THEN** reject before sending the request

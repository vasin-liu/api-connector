# dahua-device-reads Specification

## Purpose

视频设备与统计查询共用大华会话，部分响应含敏感配置。

采用 DTO 白名单，递归过滤 children，深度超过 64 时失败。车型入口 POST 转 GET，保留设备页字段。

## Requirements

### Requirement: Device and statistic reads
Web SHALL map the seven fixed operations and filter nested records before returning a response.

#### Scenario: Sensitive device fields
- **WHEN** an upstream device contains a password
- **THEN** remove it from the returned DTO along with undeclared fields

#### Scenario: Tree
- **WHEN** device nodes contain children
- **THEN** recursively project the same declared fields at every level

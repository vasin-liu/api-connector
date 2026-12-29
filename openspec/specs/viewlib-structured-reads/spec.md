# viewlib-structured-reads Specification

## Purpose

视图库结构化检索和轨迹统计不依赖旧浏览器会话。

只发 DTO 字段，保留基础类型默认值。默认关闭，固定源站，错误不得转换为空数据。

## Requirements

### Requirement: Structured archive reads
Web SHALL send projected requests to fixed archive endpoints without forwarding inbound credentials.

#### Scenario: Successful response
- **WHEN** StatusCode is 200 with a valid Data payload
- **THEN** return the corresponding typed list or count with legacy field names

#### Scenario: Missing data
- **WHEN** Data is missing on success
- **THEN** fail without returning a fabricated zero or empty page

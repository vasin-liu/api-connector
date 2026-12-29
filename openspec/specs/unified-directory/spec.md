# unified-directory Specification

## Purpose

DataSync 需要组织和人员的全量、增量读取，旧接口使用不同的登录和业务认证。

使用部署端固定相对路径和 HTTPS 源站，复用引擎会话，登录仅在传输边界注入 Basic。按旧字段过滤，返回 list 和 total，缺少元数据默认 0。

## Requirements

### Requirement: Directory queries
Web SHALL isolate Basic login credentials from Bearer directory reads and preserve full and incremental request fields.

#### Scenario: Successful read
- **WHEN** the caller queries organizations or users
- **THEN** reuse a valid session and map payload data and metadata to list and total

#### Scenario: Rejected login
- **WHEN** the login response has no valid token
- **THEN** send no business request and reveal no credentials

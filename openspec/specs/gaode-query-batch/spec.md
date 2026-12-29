# gaode-query-batch Specification

## Purpose

第二批验证跨厂商带签名的只读迁移，覆盖高德交通中可由标量参数表达的查询。

按 VO 白名单取值。按参数名自然序拼接未编码值，复用运行时 HMAC-SHA256，最后编码。独立凭据和实例，禁止重放。

## Requirements

### Requirement: Signed read batch
Web SHALL preserve legacy POST paths, project DTO fields and authenticate each upstream GET with server credentials.

#### Scenario: Valid query
- **WHEN** a caller submits a supported JSON query with a valid token
- **THEN** send one signed GET and map code 0 to business success and other codes to failure

#### Scenario: Isolation
- **WHEN** the instance is disabled or the caller is unauthorized
- **THEN** no vendor request is sent

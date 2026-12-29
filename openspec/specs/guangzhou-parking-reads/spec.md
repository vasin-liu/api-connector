# guangzhou-parking-reads Specification

## Purpose

广州停车查询使用双层服务信封和不同的分页约定。

每条独立部署，固定嵌套 URL。服务端注入路内、路外应用凭据，调用者不可覆盖。缺失列表和凭据回显拒绝。

## Requirements

### Requirement: Guangzhou parking reads
Web SHALL build the route-specific nested envelope from trusted service settings.

#### Scenario: Missing pagination
- **WHEN** the caller omits pagination
- **THEN** use page one and size 100000 for road lists or 100 for games parking

#### Scenario: Invalid response
- **WHEN** a reply lacks the list or echoes a credential
- **THEN** fail without returning partial records or secrets

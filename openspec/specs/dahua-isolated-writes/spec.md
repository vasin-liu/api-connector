# dahua-isolated-writes Specification

## Purpose

旧违法库收藏、事件删除涉及不可重放的变更操作。

沿用 B27 会话登录，禁止业务 401 重发。校验删除列表非空，限制响应字段。两条路由独立回退。

## Requirements

### Requirement: Isolated vehicle mutations
The host SHALL send each authorized mutation at most once to its fixed endpoint after authentication.

#### Scenario: Ambiguous outcome
- **WHEN** the vendor times out or responds with 401 or 503
- **THEN** report failure without replay

#### Scenario: Invalid removal
- **WHEN** the record ID list is empty
- **THEN** reject before login or dispatch

#### Scenario: Business rejection
- **WHEN** a deletion returns a nonzero code
- **THEN** report the vendor failure without a true result

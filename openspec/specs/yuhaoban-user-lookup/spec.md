# yuhaoban-user-lookup Specification

## Purpose

禹好办用户查询需要隔离每个请求的用户票据并兼容两代签名约定。

用户票据为单次请求私有值，按内部调用 ID 在发送时取出，退出时清理，不进入引擎输入。固定出站地址和空对象。响应仅投影声明字段，拒绝凭据回显。版本只能由部署选择。

## Requirements

### Requirement: Per-request user lookup
Web SHALL bind the caller-supplied subject token only to the configured user lookup and return projected user fields.

#### Scenario: Version-specific authentication
- **WHEN** the deployment selects v1.2 or v2
- **THEN** use the corresponding signature, timestamp unit and nonce length

#### Scenario: Nested failure
- **WHEN** the inner envelope reports failure
- **THEN** fail without exposing user details or tokens

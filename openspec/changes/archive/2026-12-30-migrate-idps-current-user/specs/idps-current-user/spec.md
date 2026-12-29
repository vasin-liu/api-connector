## ADDED Requirements

### Requirement: 查询当前用户
Web SHALL 用独立票据调用固定身份查询并拒绝凭据回显。

#### Scenario: 业务拒绝
- **WHEN** success 为 false
- **THEN** 业务码 400 且丢弃数据

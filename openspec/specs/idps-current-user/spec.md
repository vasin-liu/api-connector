# idps-current-user Specification

## Purpose

保留两个当前用户查询别名。

票据发送前单次绑定，拒绝回显和嵌套凭据。

两控制器调用 IdpsClient.currentUser。

## Requirements

### Requirement: 查询当前用户
Web SHALL 用独立票据调用固定身份查询并拒绝凭据回显。

#### Scenario: 业务拒绝
- **WHEN** success 为 false
- **THEN** 业务码 400 且丢弃数据

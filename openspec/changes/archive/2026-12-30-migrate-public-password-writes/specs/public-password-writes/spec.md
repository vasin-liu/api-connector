## ADDED Requirements

### Requirement: 公服密码单次写入
Web SHALL 隔离修改与重置权限并仅发送一次 POST。

#### Scenario: 结果未知
- **WHEN** 返回不可解析的响应
- **THEN** 报错且禁止 PUT 重发

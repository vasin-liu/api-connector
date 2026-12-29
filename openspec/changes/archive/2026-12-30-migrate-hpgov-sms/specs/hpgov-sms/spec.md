## ADDED Requirements

### Requirement: 政务短信发送
Web SHALL 将手机号和正文与部署凭据组合为单次表单请求。

#### Scenario: 业务拒绝
- **WHEN** 上游返回非零状态
- **THEN** 返回 false，传输失败则报错且不重发

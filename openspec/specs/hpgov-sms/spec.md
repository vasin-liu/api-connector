# hpgov-sms Specification

## Purpose

承接黄埔短信发送。

凭据由部署注入，表单逐项编码，禁止重试。

HpGovSmsClient 对固定 /emp/send 发送表单。

## Requirements

### Requirement: 政务短信发送
Web SHALL 将手机号和正文与部署凭据组合为单次表单请求。

#### Scenario: 业务拒绝
- **WHEN** 上游返回非零状态
- **THEN** 返回 false，传输失败则报错且不重发

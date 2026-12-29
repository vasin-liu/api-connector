# tcpl-session-keepalive Specification

## Purpose

承接大华 TCPL 保活。

票据仅用于请求内，绑定固定目标的主体和 X-Subject-Token，响应正文不外发。

## Requirements

### Requirement: TCPL 保活
Web SHALL 仅对指定会话发送一次保活且不返回凭据。

#### Scenario: 上游失败
- **WHEN** HTTP 请求失败
- **THEN** 报错且不重试

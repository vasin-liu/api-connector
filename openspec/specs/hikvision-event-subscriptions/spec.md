# hikvision-event-subscriptions Specification

## Purpose

旧海康事件订阅和取消订阅接口会修改上游状态，必须隔离授权和回调目标，避免超时后重复提交。

两个独立实例各自设置网关令牌和签名凭据。启用订阅时要求部署指定完整 HTTP(S) 回调 HIKSUBSCRIBE_EVENT_DEST，不允许用户信息或片段，请求必须严格匹配。订阅 subType 默认 0，可选 eventLvl 各值限 0–3。取消订阅仅接受 eventTypes。按正文实际字节签名，一次发送，不跟随重定向，不自动认证重试。非业务响应和超时按网关错误处理，不声称写入失败已确认。

## Requirements

### Requirement: Isolated subscription mutations
Web SHALL require independent activation of subscription and cancellation, sign each accepted POST and attempt each mutation at most once.

#### Scenario: Invalid target or event list
- **WHEN** the supplied callback differs from the configured destination or event types are missing or empty
- **THEN** reject the mutation before any vendor call

#### Scenario: Successful submission
- **WHEN** the signed operation returns code zero
- **THEN** return the success envelope with boolean true irrespective of vendor data

#### Scenario: Business rejection
- **WHEN** a nonzero vendor status is received
- **THEN** return code 500 with boolean false and omit vendor diagnostics

#### Scenario: Unknown outcome
- **WHEN** the upstream times out or disconnects
- **THEN** report a gateway failure without repeating the write

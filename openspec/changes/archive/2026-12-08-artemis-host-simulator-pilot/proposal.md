# Proposal

## Why

Artemis 协议包已通过 loopback HTTP 和 CI 验证。下一步需要用已部署的宿主对接作为基线，确认 `api-connector` 能复用实际接口契约，并提供可重复的故障验收。

## What Changes

- 以 `system-thirdpart` 的 `HikvisionClient` 和 Artemis SDK 1.1.3 为基线，选取剩余车位和监控点查询两个 POST 接口。
- 搭建本地模拟厂商服务，用同一套脱敏契约对照原 SDK 和 `api-connector` 的请求与业务响应。
- 验证显式重试后的重签、响应超时后的重放约束，以及等待期间取消。
- 记录第二个接口的接入成本，并列出仍需真实网关抽验的项目。

## Capabilities

### New Capabilities

### Modified Capabilities

- `protocol-validation` 增加 Artemis 宿主模拟对照和故障验收。

## Impact

涉及 Artemis 协议测试和样例。试点交付保存在 `api-connector`。源仓用于读取契约和运行隔离的 SDK 基线。模拟服务只接收合成凭据和样例，真实厂商抽验安排在后续。

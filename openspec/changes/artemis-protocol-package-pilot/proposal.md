# Proposal

## Why

Artemis 已有 GET 和原始 JSON POST 的签名向量及 FakeTransport 回归。宿主试点还需要一个独立验证入口，以及 HTTP 客户端实际发送内容与签名输入一致的证据。

## What Changes

- 复用 Artemis 定义和已知签名向量，提供可在本地和 CI 执行的协议验证入口。
- 对失败样例报告第一个出现差异的签名阶段，并保护凭据。
- 用选定的宿主 HTTP 客户端连接本地测试服务，验证请求与超时、取消及重放行为。
- 厂商联调及第二个业务接口接入安排在后续试点。

## Capabilities

### New Capabilities

### Modified Capabilities

- `protocol-validation` 增加 Artemis 协议包的独立验证和本地 HTTP 验收要求。

## Impact

涉及 Artemis 协议样例、运行时测试、测试用传输适配及执行说明。沿用现有运行时 API 和重放策略。

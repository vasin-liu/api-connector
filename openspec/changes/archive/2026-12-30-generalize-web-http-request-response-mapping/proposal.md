# Proposal

## Why
静态基线包含 279 条 POST。现有执行器固定 GET 与百度响应，无法区分调用头、路径变量、查询串和结构化请求体。

## What Changes
扩展 Web 操作注册与 HTTP 传输，增加可配置的结果判断和路径提取，通过第二厂商本地桩验证。

## Capabilities

### New Capabilities
- `web-http-mapping` 定义通用 HTTP 输入输出与协议一致性。

### Modified Capabilities
- `flow-runtime` 显式指定 input.object 时仅序列化对应执行变量，避免把执行上下文混入请求体。

## Impact
涉及 Web、FlowRuntime 的显式对象输入、协议资源、测试与文档。未指定 input.object 的既有协议保持原行为。无生产切流或真实厂商调用。

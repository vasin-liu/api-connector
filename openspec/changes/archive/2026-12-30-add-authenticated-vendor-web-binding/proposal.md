# Proposal

## Why
已接入的 GET 与 POST 无法验证多凭据动态签名。需要在 Web 到实际 HTTP 字节的链路验证海康只读查询。

## What Changes
引入默认关闭的 Artemis 实例、独立 AppKey 和 AppSecret，沿用运行时签名节点，验证请求体摘要、动态头、实例隔离和失败行为。

## Capabilities

### New Capabilities
- `authenticated-vendor-web` 为受控实例提供签名 POST 兼容入口。

### Modified Capabilities
无，保留旧操作的配置语义。

## Impact
Web 宿主、绑定资源、离线 HTTP 测试及部署说明。无真实凭据和生产流量。

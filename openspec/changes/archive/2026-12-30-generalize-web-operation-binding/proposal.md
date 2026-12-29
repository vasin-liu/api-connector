# Proposal

## Why
首个试点在 Controller 和执行器中固定了操作。第二条只读路由需要共享鉴权、实例、传输和结果映射。

## What Changes
通过受控绑定表关联入口、实例、协议定义、参数及响应投影，增加驾车路线查询，保留建议查询的配置和行为。

## Capabilities

### New Capabilities
- `web-operation-binding` 声明式 GET 操作及百度驾车兼容入口。

### Modified Capabilities
无。沿用建议查询契约。

## Impact
仅修改 Web 模块、离线测试与文档。无生产切流。

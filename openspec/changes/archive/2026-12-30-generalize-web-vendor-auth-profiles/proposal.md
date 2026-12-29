# Proposal

## Why
Web 当前根据厂商绑定选择头、凭据和响应。新增同类会话操作仍需修改 Java。

## What Changes
引入可复用命名认证配置，按实例注入凭据与端点。将登录和失效条件留在协议 YAML，业务字段和错误包装归入操作。迁移五个现有操作，以独立配置的第二种会话协议验证复用。

## Capabilities

### New Capabilities
- `vendor-auth-profiles` 提供认证声明、跨资源校验和隔离执行。

### Modified Capabilities
无。保持既有接口和环境变量。

## Impact
变更 Web 内嵌配置结构和宿主装配。回归中修复运行时对延迟认证挑战重复登录的问题，沿用既有会话代次契约。无外部部署和生产流量。

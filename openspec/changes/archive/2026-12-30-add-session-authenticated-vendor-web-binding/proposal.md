# Proposal

## Why
旧九识轨迹查询依赖动态登录和到期时间。现有宿主只处理无状态和签名请求。

## What Changes
接入只读轨迹查询，按实例隔离令牌和 Cookie，合并并发刷新并限制认证失败重放。

## Capabilities

### New Capabilities
- `session-vendor-web` 九识会话查询及 HTTP 生命周期。

### Modified Capabilities
- `session-auth` 增加可选的业务前认证和厂商响应有效期，沿用单飞和代次约定。

## Impact
Web、运行时会话支持、离线测试和运维文档。默认关闭，不访问真实厂商。

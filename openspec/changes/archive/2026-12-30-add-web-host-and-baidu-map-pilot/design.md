# Design

## Context
旧服务有 427 条静态路由，首批只有四组推导样例。

## Goals / Non-Goals
完成单实例本地端到端验证。暂不切流、部署网关或引入 DataSync。

## Decisions
Spring Boot 独立模块通过 ApiClient 执行协议。默认仅监听回环，可信网关注入 Bearer 凭证，客户端无需持有厂商 ak。固定时钟仅用于测试。上游协议或传输异常映射为 502，超时 504。

## Risks / Trade-offs
认证接入、缺参和异常序列化仍需对照旧环境。离线桩禁止双发。回滚时恢复原网关路由。

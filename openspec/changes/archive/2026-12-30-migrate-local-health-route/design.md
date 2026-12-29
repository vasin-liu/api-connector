## Context
IndexController.healthz 返回无数据的 Result.success()。
## Goals / Non-Goals
只表示本地存活，不承诺外部服务在线。
## Decisions
使用本地 GET 路由，返回 200、处理成功和毫秒时间戳。不需调用方凭据，不访问第三方。
## Risks / Trade-offs
仅公开固定响应。回退部署时切回旧探针。
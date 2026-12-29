## Context
KedaClient 依赖 jwt-token。查询成功码为 200，写入为字符串 0。
## Goals / Non-Goals
仅迁移四个固定接口，不开放登录。
## Decisions
分实例部署，各自鉴权。仅使用固定上游请求方法、路径和字段白名单。
## Risks / Trade-offs
写入结果不明时禁止重试。仅用本地桩验证。禁用对应实例并核对在途写入后回退旧入口。

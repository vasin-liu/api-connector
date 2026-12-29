## Context
PublicServiceClient 分别提交 JSON 和查询参数。
## Goals / Non-Goals
只核验已有票据，不签发。
## Decisions
票据在传输前单次取出，固定路径，响应字段白名单。
## Risks / Trade-offs
旧 GET 使用查询串，部署关闭访问日志参数。关闭 publicsso.enabled 回退。

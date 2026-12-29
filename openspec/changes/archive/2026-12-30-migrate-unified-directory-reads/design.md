## Context
旧 GzUnityUserClient 对同一主机的 SSO 路径发空表单和 Basic，对四个业务路径发 JSON 和 Bearer。
## Goals / Non-Goals
隔离内部凭据，分页与增量游标仍由调用方推进。不暴露令牌接口，不触发人员同步写入。
## Decisions
使用部署端固定相对路径和 HTTPS 源站，复用引擎会话，登录仅在传输边界注入 Basic。按旧字段过滤，返回 list 和 total，缺少元数据默认 0。
## Risks / Trade-offs
核实现场 SSO 查询串、过期时间和字段别名。恢复旧网关后关闭独立实例。
## Context
XinKongInvokeService 先查计划再查阶段，未调用注释掉的相位接口。云创分支返回 null。
## Goals / Non-Goals
保留计划顺序和车道展开顺序，不补造数据。
## Decisions
固定两份协议，第二次请求由服务端发起。两份结果均有效才返回。阶段和车道按旧 DTO 字段白名单转换。
## Risks / Trade-offs
两次读取不保证同一快照，关闭 utcsplan.enabled 回退。

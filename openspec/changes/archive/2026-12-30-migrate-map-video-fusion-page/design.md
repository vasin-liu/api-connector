## Context
MapServiceClient 以非空 DTO 字段查询，响应 status 作为 Result 编码。
## Goals / Non-Goals
保留分页与大整数，不解析或访问播放地址。
## Decisions
固定 GET 目标，禁止重放。投影记录字段和 fusedParam 对象，拒绝缺失列表。
## Risks / Trade-offs
默认超时 500 毫秒，需现场核对。关闭 fusionpage.enabled 回退。

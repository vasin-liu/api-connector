## Context
NavinfoClient.getServiceRequest 使用 serviceUrl 和 1000 毫秒超时。
## Goals / Non-Goals
只接入 listProcess，新增区域仍独立管理。
## Decisions
POST JSON 转 GET，日期采用 yyyyMMdd，按 errcode 映射结果，保留两个地理对象。
## Risks / Trade-offs
现场核对日期与空对象。关闭实例恢复旧路径。
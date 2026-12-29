## Context
旧服务提交任务后返回 true，字段缺失返回 false。
## Goals / Non-Goals
保持受理语义，不提供落库确认。
## Decisions
有界队列，拒绝时 503，单次发送，失败仅记录计数与事件，不输出载荷。
## Risks / Trade-offs
进程崩溃可能丢失未投递任务，正常关闭排空，关闭 publiclog.enabled 回退。

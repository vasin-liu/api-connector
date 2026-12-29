## Context
PciTransClient 发 JSON 并读取事件流，映射首个 choice。
## Goals / Non-Goals
逐事件交付，不缓冲完整响应，不提供动态模型网关。
## Decisions
仅固定检索路径使用 StreamBody，限制单事件、总时间及源站，禁止重放。保留注释和结束标志语义，异常中止。
## Risks / Trade-offs
流开始后无法改 HTTP 状态。关闭 pcistream.enabled 回退。

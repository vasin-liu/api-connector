## Context
IdpsController 使用空 TreeMap 查询常驻停车场。
## Goals / Non-Goals
保留 DTO 字段，不接受外部签名参数。
## Decisions
复用 IDPS 签名实例，无查询串，缺失列表显式失败。
## Risks / Trade-offs
与已有 IDPS 共享开关。按网关路径回退。

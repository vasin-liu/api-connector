## Context
ViewLibClient 使用 GET 和可选 SupplierCode。
## Goals / Non-Goals
按 PersonDetailsDTO 投影，不接收调用方身份 Cookie。
## Decisions
限制路径段，递归映射嵌套字段。
## Risks / Trade-offs
关闭 viewreads.enabled 回退，现场确认无类型列表。

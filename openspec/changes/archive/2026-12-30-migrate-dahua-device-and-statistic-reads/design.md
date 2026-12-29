## Context
旧 devicesInfo DTO 包含 password。出于凭据隔离，禁止返回此字段，需确认调用方不依赖它。
## Goals / Non-Goals
仅查询，不开放设备控制。
## Decisions
采用 DTO 白名单，递归过滤 children，深度超过 64 时失败。车型入口 POST 转 GET，保留设备页字段。
## Risks / Trade-offs
复用 B27 登录限制，设备详情必须独立验证脱敏差异。回退通过网关按路径恢复旧路由。
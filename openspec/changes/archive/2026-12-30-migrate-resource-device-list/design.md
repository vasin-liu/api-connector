## Context
旧版七种设备别名使用 token 头和 GET，按在线值派生状态。
## Goals / Non-Goals
保留七类设备，不包含返回设备口令的新版。
## Decisions
固定别名和字段，时间戳由调用方推进。
## Risks / Trade-offs
现场比对日期格式，关闭 resplatform.enabled 回退。

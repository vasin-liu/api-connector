## Context
AddDefineAreaRequest 带默认 subjectId，UnifyFlagDTO 将 false 映射为成功。
## Goals / Non-Goals
复用 JSON POST，只做环回验证，不访问实际设备。
## Decisions
分离实例与入口令牌。过滤请求和响应字段，保留旧 flagView。失败或未知结果不自动重放。
## Risks / Trade-offs
现场核对授权和业务响应。按入口停用并恢复旧路由，结果未知先核对状态。
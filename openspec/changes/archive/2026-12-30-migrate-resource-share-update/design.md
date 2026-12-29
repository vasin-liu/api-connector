## Context
ResourcePlatformClient 只按 statusCode 是否为 200 判定是否更新成功，控制器包装 Result.success(Boolean)。
## Goals / Non-Goals
仅支持 DataSharePlatVO 字段，不允许调用方注入认证信息或目标。
## Decisions
独立写实例，默认关闭。空投影拒绝，状态缺失显式失败，明确业务拒绝返回 false。任何不确定写入不重放。
## Risks / Trade-offs
启用前核对授权范围，关闭 resshare.enabled 回退，超时后人工核对状态。

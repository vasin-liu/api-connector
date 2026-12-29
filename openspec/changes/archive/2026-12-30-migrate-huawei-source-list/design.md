## Context
HuaweiController 调用 AbstractArrayInvokeService.getCode3rdList，按配置顺序提取 code3rd。
## Goals / Non-Goals
只返回公开编码，不暴露实例配置，不访问厂商。
## Decisions
按部署清单顺序读取，令牌授权，配置缺失或非法时启动失败。默认关闭。
## Risks / Trade-offs
上线前比对旧实例列表。关闭 huawei-sources.enabled 回退。凭据入口按原决策保留在未迁移集合。

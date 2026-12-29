## Context
PublicServiceClient 首次 POST，异常再 PUT。
## Goals / Non-Goals
保留首次调用和业务布尔值，排除未知结果重发。
## Decisions
分别部署令牌。密码只在请求私有载荷中传递，禁止记录参数。
## Risks / Trade-offs
仅支持 PUT 的现场保持关闭。关闭对应 enabled 回退。

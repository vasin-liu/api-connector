## Context
BaiduAgitsClient 在 /oauth/token 发送 Basic 和表单，业务 GET 使用 Bearer。
## Goals / Non-Goals
保留预测窗口和分页，不开放令牌获取接口。
## Decisions
固定两条路径，令牌提前 60 秒过期。单次认证失败不发业务请求。401 最多刷新一次。凭据和令牌不得回显。
## Risks / Trade-offs
默认总超时 5 秒，覆盖首次授权。关闭 agits.enabled 回退。

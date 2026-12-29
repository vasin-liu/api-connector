## Context
GoldmsgClient 使用 ticket 登录，读取 data.token 和 expiryTime 后查询 /api/file/list。
## Goals / Non-Goals
保留查询参数、毫秒窗口和分页，不开放令牌查询。
## Decisions
复用登录前置流程。换算绝对到期时间，令牌在最终发送前仅写入固定路径的 _token，禁止作为请求头出站。拒绝令牌回显。
## Risks / Trade-offs
时间戳单位待现场核对。关闭 goldmsg.enabled 回退。

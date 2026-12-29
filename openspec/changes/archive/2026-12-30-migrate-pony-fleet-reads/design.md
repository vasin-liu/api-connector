## Context
旧客户端 POST JSON 登录，使用 token 头访问九个固定 GET 路径。
## Goals / Non-Goals
复用引擎会话 23 小时，不公开登录令牌。
## Decisions
七个业务查询按 success 判定，施工及坏灯直接读取 DTO。施工分页默认 1 和 20。坏灯旧请求忽略筛选。
## Risks / Trade-offs
时间与枚举序列化待核对。停用实例并恢复旧路由。

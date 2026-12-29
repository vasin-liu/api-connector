## Context
QyhMetroClient 使用部署端 queryUrl、passId 与 token，成功需要非空嵌套列表。
## Goals / Non-Goals
只开放固定读取，调用方不能指定上游地址或签名参数。
## Decisions
从部署读取路径。上海时区同一时刻分别减 40 和 30 分钟。复用 SHA-256 管线，随机数字 nonce 使用安全随机数。禁止自动重试。
## Risks / Trade-offs
现场核对路径、时钟和空集语义，回退时关闭实例并恢复旧路由。
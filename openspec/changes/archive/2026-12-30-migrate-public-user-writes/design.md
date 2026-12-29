## Context
SysManageAddUserDTO 使用 JSONField 字段别名，旧更新异常后 PUT。
## Goals / Non-Goals
保留声明字段和默认值，排除异常重发。
## Decisions
与密码写入共用请求私有正文和双状态判断。更新时间按上海时区格式化。
## Risks / Trade-offs
仅 PUT 现场暂缓，关闭 publicinsert 和 publicupdate 回退。

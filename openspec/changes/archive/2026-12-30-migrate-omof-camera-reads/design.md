## Context
OmofClient 使用 USERID、PASSWORD 登录，成功返回 SecurityToken。业务成功码为 0。
## Goals / Non-Goals
保留分页和日期筛选，不导出账号口令。
## Decisions
摄像机、原始记录、共享设备分别授权。原始记录只允许部署列出的标量字段。共享别名必须在部署白名单中且为单段路径，不能指定登录地址。类型化设备投影剔除 sbyhm 和 sbkl。拒绝异常分页，不将登录或业务错误伪装为空页。
## Risks / Trade-offs
原始字段需要逐项核对，设备凭据和嵌套字段不透传。禁用单个实例回退旧网关。只做离线验证。

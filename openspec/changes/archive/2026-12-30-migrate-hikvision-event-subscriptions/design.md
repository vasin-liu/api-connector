## Context
HikvisionInvokeService 分别调用 HikvisionClient 的两个固定路径。HikvisionResult 的 code 为 0 表示成功，忽略厂商 data。旧 common-core Result.fail(false) 使用 SystemErrorType.SERVER_ERROR，返回 500、服务错误和 false。

## Goals / Non-Goals
分别控制新增订阅和取消订阅。禁止访问真实回调、自动补偿或根据错误重试。仅接受非空整型事件列表，避免空列表意外影响所有订阅。

## Decisions
两个独立实例各自设置网关令牌和签名凭据。启用订阅时要求部署指定完整 HTTP(S) 回调 HIKSUBSCRIBE_EVENT_DEST，不允许用户信息或片段，请求必须严格匹配。订阅 subType 默认 0，可选 eventLvl 各值限 0–3。取消订阅仅接受 eventTypes。按正文实际字节签名，一次发送，不跟随重定向，不自动认证重试。非业务响应和超时按网关错误处理，不声称写入失败已确认。

## Risks / Trade-offs
禁止双发及流量镜像。未知结果先通过订阅查看接口核实状态，停用开关并切回旧入口不会撤销已生效的变更。真实回调地址、请求及凭据不得记录在文档或日志。

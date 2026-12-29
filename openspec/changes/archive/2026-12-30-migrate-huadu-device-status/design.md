## Context
HuaduDevicesClient 原样发送 ReqBody，按 code、message、data 重组 Result。
## Goals / Non-Goals
仅发送 DevicePageVO 声明字段，不转发调用方令牌。
## Decisions
沿用 BasePageVO 正数规则，缺省 1 和 10。成功无数据显式失败。固定部署源站，禁用自动重放。
## Risks / Trade-offs
现场核对日期序列化和字典翻译。关闭 huadu.enabled 回退。

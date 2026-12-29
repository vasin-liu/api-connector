## Context
ParkingLotInvokeV2Service 提供默认页码。ParkingLotClient 将两层服务标识和 JSON 字符串提交到 /invok。
## Goals / Non-Goals
保留列表与序列化层级，排除厂商登录和天气查询。
## Decisions
每条独立部署，固定嵌套 URL。服务端注入路内、路外应用凭据，调用者不可覆盖。缺失列表和凭据回显拒绝。
## Risks / Trade-offs
现场核对嵌套目标、分页容量及日期格式。关闭对应实例回退。

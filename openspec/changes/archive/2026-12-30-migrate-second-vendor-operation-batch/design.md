## Context
依据旧版 GaodeTrafficClient。入口 POST 接收直接对象或 data 包装，上游 GET 使用毫秒时间戳。

## Goals / Non-Goals
只处理标量只读查询。创建、压缩、复杂转换和其他协议留在原服务。

## Decisions
按 VO 白名单取值。按参数名自然序拼接未编码值，复用运行时 HMAC-SHA256，最后编码。独立凭据和实例，禁止重放。

## Risks / Trade-offs
日期、空值和错误消息需真实样本复核。回退先切回旧路由再关闭实例。

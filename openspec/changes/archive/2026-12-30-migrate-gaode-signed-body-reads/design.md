## Context
GaodeTrafficClient.post 对 clientKey 及 timestamp 的拼接计算 HMAC。拥堵回放使用 ReqBody.data 并按 GET 全部参数排序签名。GaodeTrafficResult 以 code=0 为成功，msg 为空指针时改用 errmsg。

## Goals / Non-Goals
四条读取保持入口 POST。跳过创建、下载和需要复制 userKey 到请求体的接口。

## Decisions
通过唯一 BODY 参数、显式投影、JSON 编码管线及固定认证查询字段约束签名 POST。整数、数值、布尔、文本、数组和嵌套对象按 DTO 校验，仅允许声明字段进入上游。上游错误时拥堵接口丢弃结果，城市流量沿用 toResult。

## Risks / Trade-offs
本地无法证明线上 DTO 日期和数字类型容错。与既有 GAODE_TRAFFIC 共用配置，按路径切回旧服务。

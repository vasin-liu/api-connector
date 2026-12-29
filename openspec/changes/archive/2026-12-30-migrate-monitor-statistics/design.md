## Context
BigDataController 通过 BigDataClient 请求 serverMonit。BaseResult.toResult 使用 StatusCode。

## Goals / Non-Goals
只接入三个读取，不扩展任意地址转发。

## Decisions
按请求 DTO 白名单读取标量，缺省 catId 取实例设置。排行用 GET，其余 POST form。响应按 JsonProperty 保留字段。

## Risks / Trade-offs
日期格式需旧样本核对。关闭实例并将流量切回旧入口。
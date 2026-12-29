## Context
旧 BigDataClient 发送 crossingId，TrafficCrossingController 接收 crossingCode。BigDataResult.toResult 透传 StatusCode 和 OpDesc。最新事件由 BasePageDTO(records,current,size,total) 构造，pages 保持 0。

## Goals / Non-Goals
逐条恢复旧路由和字段。无生产调用、无重试。

## Decisions
显式事件形状使用独立 DTO 投影，保留原概览语义。空白筛选不出站，分页缺省为 1、10。缺少状态、缺少成功 Data 或错误类型时返回 502。最新事件遇到上游失败时保留错误，禁止返回成功空页。

## Risks / Trade-offs
旧实现失败时返回空页，现场需确认调用方错误处理。CROSSING 共用开关，按入口路径回退到旧服务。

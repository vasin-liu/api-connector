## Context
旧 IdpsInvokeService 顺序读取速度、拥堵指数和里程，区域接口使用两种行政区参数。
## Goals / Non-Goals
保留 DTO 数值与时间字段，无跨请求缓存。
## Decisions
复用已有签名协议，按时间升序合并。同一指标最后一条生效。旧实现可能忽略失败分支，本次拒绝返回不完整的成功结果。
## Risks / Trade-offs
三次请求会增加延迟。仅用回环桩，按路由回退旧网关。

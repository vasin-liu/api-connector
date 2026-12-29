# idps-index-reads Specification

## Purpose

路段和区域指数需要跨三个已接入的查询按时间汇合。

复用已有签名协议，按时间升序合并。同一指标最后一条生效。旧实现可能忽略失败分支，本次拒绝返回不完整的成功结果。

## Requirements

### Requirement: 交通指数聚合
Web SHALL 逐次签名查询三个指标，按时间合并并返回公里值。

#### Scenario: 指标时间不一致
- **WHEN** 三个成功响应包含不同时间
- **THEN** 返回时间并集，按升序输出，缺少指标不得填零

#### Scenario: 中途失败
- **WHEN** 第二次调用失败
- **THEN** 停止执行且不得返回部分成功

## ADDED Requirements

### Requirement: 交通指数聚合
Web SHALL 逐次签名查询三个指标，按时间合并并返回公里值。

#### Scenario: 指标时间不一致
- **WHEN** 三个成功响应包含不同时间
- **THEN** 返回时间并集，按升序输出，缺少指标不得填零

#### Scenario: 中途失败
- **WHEN** 第二次调用失败
- **THEN** 停止执行且不得返回部分成功

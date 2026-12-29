## Context
IDPS 单次查询采用 AK/SK 头签名。

## Goals / Non-Goals
接入 15 条 IDPS GET，复用引擎 HMAC 管线。 不连接生产。

## Decisions
按编码后参数排序，时间戳精确到秒，独立数字请求 ID。业务失败明确返回错误，不将缺失 obj 伪装成成功。排除写操作、聚合、令牌和自动分页。

## Risks / Trade-offs
本地回归不能证明现场配置，切回旧路由后可回退整包。

## Context
剩余高德 GET 需要数组、日期、字段别名和默认值。

## Goals / Non-Goals
迁移坐标搜索、区域分布、路口排名和路径规划四条查询。 不连接生产。

## Decisions
签名输入使用紧凑 JSON 数组。按旧 VO 处理蛇形键名，过滤嵌套响应，坐标查询缺省 type 为 2。

## Risks / Trade-offs
本地回归不能证明现场配置，切回旧路由后可回退整包。

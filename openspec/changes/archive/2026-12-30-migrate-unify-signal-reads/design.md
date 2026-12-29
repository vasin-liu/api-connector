## Context
原方纬试点仅覆盖调度，剩余读查询含空请求体、路径参数和 GeoJSON。

## Goals / Non-Goals
接入六条信控只读查询，单独控制启用和回退。 不连接生产。

## Decisions
把站点路径和空请求转换为 JSON，GeoJSON 提取经纬度，沿用 code、msg、obj/data 规则。排除登录与信控写操作。

## Risks / Trade-offs
本地回归不能证明现场配置，切回旧路由后可回退整包。

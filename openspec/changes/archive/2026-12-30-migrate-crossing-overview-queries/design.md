## Context
路口概览在 HTTP 200 时读取 Data，六条入口需要查询参数转 JSON。

## Goals / Non-Goals
迁移 11 条路口概览 GET 查询，支持 GET 转 JSON POST、列表、计数、趋势和分页。 不连接生产。

## Decisions
仅投影 VO 字段。保留旧字段大小写与分页计算。传输失败明确报错，不将失败伪装成空集。

## Risks / Trade-offs
本地回归不能证明现场配置，切回旧路由后可回退整包。

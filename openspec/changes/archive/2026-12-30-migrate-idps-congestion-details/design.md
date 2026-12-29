## Context
旧控制器按 success 判断并在失败时保留厂商 code。

## Goals / Non-Goals
迁移拥堵成因明细查询并支持失败码字段映射。 不连接生产。

## Decisions
沿用 IDPS 的四参数排序签名和五字段 DTO。缺失错误码时按网关失败处理。

## Risks / Trade-offs
本地回归不能证明现场配置，切回旧路由后可回退整包。

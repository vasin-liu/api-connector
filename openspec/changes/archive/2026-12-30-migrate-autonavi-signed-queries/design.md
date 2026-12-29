## Context
AutoNavi 的 17 条查询与高德交通共享签名规则，响应包装和分页不同。

## Goals / Non-Goals
新增独立实例和 17 条 POST 查询，保留列表别名与两条分页转换。 不连接生产。

## Decisions
仅使用本类非空字段。分页参数按旧 BasePageVO 处理，totalPage 映射 total。关闭自动重放。

## Risks / Trade-offs
本地回归不能证明现场配置，切回旧路由后可回退整包。

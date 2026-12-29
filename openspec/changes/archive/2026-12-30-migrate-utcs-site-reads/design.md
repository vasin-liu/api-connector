## Context
SchedulePlanModel 按 code3rd 分发。这三条查询仅 xinKong 有实现，yunChuang 均返回 null。静态车道使用 siteCode 参数和相同源站。
## Goals / Non-Goals
保留输入、页码和 DTO，不推测空实现。
## Decisions
固定源站，校验分发码，映射 crossId 为 siteCode。仅分页透传 obj 对象，车道及道路按 DTO 投影。
## Risks / Trade-offs
缺失数据显式失败。关闭 utcssite.enabled 回退。分页内容和状态码仍待真实样本验证。

静态车道通过 PARAM_BODY 把唯一非空参数映射成同名 JSON 字段，沿用出站对象协议校验。已分批的路由优先登记测试证据，再按控制器分类未分批项。

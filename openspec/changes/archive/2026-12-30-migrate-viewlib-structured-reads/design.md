## Context
ViewLibClient 对三条读取使用固定 POST 路径。成功由 StatusCode 判定，Hutool PageResult 继承 ArrayList。轨迹 DTO 的 StorageTime 对应 shotTime，ShotTime 对应 storageTime。
## Goals / Non-Goals
保留分页入参、数组和计数，排除携带浏览器 Cookie 的其他操作。
## Decisions
只发 DTO 字段，保留基础类型默认值。默认关闭，固定源站，错误不得转换为空数据。
## Risks / Trade-offs
现场确认分页序列化、时间格式及标识列表类型。关闭 viewreads.enabled 回退。

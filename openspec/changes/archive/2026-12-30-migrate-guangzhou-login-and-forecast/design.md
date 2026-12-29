## Context
ParkingLotClient 使用 /invok 双层信封。预报 content 是 JSON，按上海时区和当地小时选图标。
## Goals / Non-Goals
登录只验证是否取得有效票据。其余停车列表不依赖登录，不共享或返回令牌。
## Decisions
两个实例独立授权。禁用 XML 外部实体及 DTD。日期和时分精确匹配，区域包含匹配。上游异常显式失败。
## Risks / Trade-offs
待核对真实时间格式。关闭对应 enabled 回退。

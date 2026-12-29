## Context
HikvisionController 与 HikvisionInvokeService 按 resourceType 分派，HikvisionClient 向固定 Artemis URI 提交 JSON。HikResultPageDTO 允许缺少页码字段，HikDeviceResourcePageDTO 要求提供分页信息。

## Goals / Non-Goals
只接入 resourcesPage、resourceDetail、monitoringPointSearch、monitoringPointTimeRange、getOnlineEncodeDevice、publishTerminalDeviceList 和 eventService/eventSubscriptionView。排除写订阅、截图、登录、图片和 PMS。

## Decisions
使用独立 HIKVISION_READ 实例共用签名声明。投影后按实际字节签名。带默认值的分页响应按 0、1、10 补全 total、pageNo、pageSize，终端请求默认 pageNo=1、pageSize=500。页数向上取整。按类型隔离字段并将时间转为上海时间。无参查看发送空 JSON。上游失败不返回部分数据，不重试。

## Risks / Trade-offs
对非成功码带数据或分页列表缺失的响应按失败处理，避免误报成功。旧系统样本需校验空列表、日期格式和数值类型。关闭 hikread 并恢复旧路由即可回退。

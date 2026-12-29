## Context
QyhUavInfoClient 固定 POST deviceList，无厂商认证。
## Goals / Non-Goals
仅支持单页查询，分页推进由调用方负责。
## Decisions
按 BasePageVO 默认 1 和 10，忽略上游回传的页码，保留总数和记录。时间按上海时区。
## Risks / Trade-offs
缺失数据时拒绝成功。仅本地桩验证。关闭实例并切回旧入口。

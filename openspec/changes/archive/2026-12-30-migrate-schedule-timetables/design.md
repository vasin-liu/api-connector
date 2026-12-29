## Context
SchedulePlanModel 分发至信控和云创。前者按日计划时间段转换，后者按周拆分和排序。
## Goals / Non-Goals
保留单日全天、末段回环和原始星期名。不接受任意厂商和 URL。
## Decisions
共用入站令牌，两个固定源站与独立执行器。云创未配置时拒绝该分支。上游失败明确返回失败。
## Risks / Trade-offs
需现场核实时间格式和来源配置。关闭 timetable.enabled 回退。

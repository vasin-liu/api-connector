## Context
XinKongInvokeService 读取战略周期并逐条映射指标。
## Goals / Non-Goals
保留时间窗口与统计时间，不推测云创空实现。
## Decisions
固定 getstrategiccycle，时间按上海本地时间解析，结束时间另输出十四位数字。非法时间显式失败。
## Risks / Trade-offs
日期序列化待旧样本核对。关闭 utcsphase.enabled 回退。

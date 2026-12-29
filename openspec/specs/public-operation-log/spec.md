# public-operation-log Specification

## Purpose

承接公服操作日志。

有界队列，拒绝时 503，单次发送，失败仅记录计数与事件，不输出载荷。

旧服务提交任务后返回 true，字段缺失返回 false。

## Requirements

### Requirement: 操作日志受理
Web SHALL 对有效事件异步投递一次，仅以布尔值表示受理。

#### Scenario: 缺少操作描述
- **WHEN** reqDesc 为空
- **THEN** 返回 false 且无出站请求

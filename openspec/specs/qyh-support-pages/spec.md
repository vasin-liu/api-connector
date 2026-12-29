# qyh-support-pages Specification

## Purpose

保障车辆与保障任务共享 GCI 分页协议，各用独立数据集。

按 GCIBaseVO 使用指定业务标识，外层字符串分页，内层数字分页。各数据集分别注入密钥。

## Requirements

### Requirement: 全运会保障分页
Web SHALL 分别使用部署凭据和固定数据集，按请求页码还原结果。

#### Scenario: 请求分页
- **WHEN** 传入计划日期、页码和页大小
- **THEN** 发送 plan_date 和内外两层分页，忽略调用方业务标识

#### Scenario: 数据集拒绝
- **WHEN** retCode 非零
- **THEN** 返回业务错误且不回显失败数据

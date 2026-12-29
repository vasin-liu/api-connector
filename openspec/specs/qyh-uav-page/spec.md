# qyh-uav-page Specification

## Purpose

无人机设备列表依赖旧分页契约。

按 BasePageVO 默认 1 和 10，忽略上游回传的页码，保留总数和记录。时间按上海时区。

## Requirements

### Requirement: 无人机设备分页
Web SHALL 使用固定设备列表目标和请求页码，拒绝泄露额外字段。

#### Scenario: 默认分页
- **WHEN** 未指定页大小或输入非正数
- **THEN** 采用 10 并在响应保留该页大小

#### Scenario: 上游缺页
- **WHEN** 成功信封没有数据
- **THEN** 返回失败

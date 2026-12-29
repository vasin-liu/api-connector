# view-person-detail Specification

## Purpose

补齐档案详情查询。

限制路径段，递归映射嵌套字段。

ViewLibClient 使用 GET 和可选 SupplierCode。

## Requirements

### Requirement: 档案详情
Web SHALL 仅转发人员标识和可选供应商编码。

#### Scenario: 详情缺失
- **WHEN** 上游成功但未返回详情对象
- **THEN** 报错并禁止伪造空档案

# resource-device-list Specification

## Purpose

承接资源设备全量和增量查询。

固定别名和字段，时间戳由调用方推进。

旧版七种设备别名使用 token 头和 GET，按在线值派生状态。

## Requirements

### Requirement: 资源设备列表
Web SHALL 限定七类设备并按记录派生在线状态。

#### Scenario: 未知设备别名
- **WHEN** 任意路径作为设备别名
- **THEN** 本地拒绝并不访问厂商

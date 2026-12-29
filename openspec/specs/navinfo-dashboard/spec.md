# navinfo-dashboard Specification

## Purpose

Navinfo 读查询采用无会话 GET 和布尔成功标记。

单独前缀和源站。写操作和另一源站留待独立变更。

迁移五条看板读取接口，保持默认参数、大小写和分页解包。 不连接生产。

## Requirements

### Requirement: navinfo-dashboard
Web SHALL expose five Navinfo GET queries using the original paths and boolean result contract.

#### Scenario: Jam detail
- **WHEN** areaID is provided and page arguments are omitted
- **THEN** send areaId with pageNum 1 and pageSize 1000 and return result.list

#### Scenario: Missing required parameter
- **WHEN** the caller omits a required input
- **THEN** reject it without contacting the vendor

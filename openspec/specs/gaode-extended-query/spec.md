# gaode-extended-query Specification

## Purpose

剩余高德 GET 需要数组、日期、字段别名和默认值。

签名输入使用紧凑 JSON 数组。按旧 VO 处理蛇形键名，过滤嵌套响应，坐标查询缺省 type 为 2。

## Requirements

### Requirement: gaode-extended-query
Web SHALL preserve typed signed query values, nested response fields and four legacy POST paths.

#### Scenario: String array
- **WHEN** the caller supplies objIds
- **THEN** sign and forward the same compact JSON array

#### Scenario: Missing type
- **WHEN** the coordinates result omits type
- **THEN** return type 2

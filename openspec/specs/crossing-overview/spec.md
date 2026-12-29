# crossing-overview Specification

## Purpose

路口概览在 HTTP 200 时读取 Data，六条入口需要查询参数转 JSON。

仅投影 VO 字段。保留旧字段大小写与分页计算。传输失败明确报错，不将失败伪装成空集。

## Requirements

### Requirement: crossing-overview
Web SHALL map eleven crossing overview routes to the existing upstream GET or POST contract.

#### Scenario: Query conversion
- **WHEN** a caller supplies optional filters
- **THEN** forward declared nonempty filters once without credentials

#### Scenario: Invalid page
- **WHEN** a required page number is missing
- **THEN** reject the request before any outbound call

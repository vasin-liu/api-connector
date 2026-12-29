# navinfo-process-query Specification

## Purpose

处置信息查询与原有看板使用不同源站。

POST JSON 转 GET，日期采用 yyyyMMdd，按 errcode 映射结果，保留两个地理对象。

## Requirements

### Requirement: Process list
Web SHALL issue a single GET to the configured service origin using only declared filters.

#### Scenario: Valid query
- **WHEN** the caller posts valid calendar dates
- **THEN** return total and datas with geometry objects

#### Scenario: Invalid date
- **WHEN** a date is invalid
- **THEN** reject the request before dispatch

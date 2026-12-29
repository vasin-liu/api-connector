# idps-congestion-suggestions Specification

## Purpose

旧建议查询按分页参数是否缺省返回两种不同形状。

仅对显式声明的读取启用兼容聚合。双缺省从第 1 页起每页 200 条并逐页签名，单页透传。提前空页且已知总数未满足时失败，禁止返回部分数据。

## Requirements

### Requirement: idps-congestion-suggestions
Web SHALL return a page for paged requests and aggregate complete results for the legacy unpaged request.

#### Scenario: No pagination
- **WHEN** both page arguments are absent
- **THEN** sign each page independently and concatenate rows until the total is reached

#### Scenario: Single page
- **WHEN** the caller supplies page and page_size
- **THEN** preserve page metadata and send one request

#### Scenario: Intermediate failure
- **WHEN** a later page fails
- **THEN** discard accumulated rows and return the failure

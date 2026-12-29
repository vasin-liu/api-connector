# keytop-parking Specification

## Purpose

既有科拓协议示例使用支付样例，不能承接真实停车查询。

派生毫秒时间和数字请求号，复用引擎 sorted-query、HASH sink、MD5 大写摘要和 concat。按旧 DTO 限定字段，校验日期。固定第 1 页，默认 1000 条。失败不重试。

## Requirements

### Requirement: Parking read bindings
Web SHALL bind trusted app credentials and generated request metadata to the two fixed parking queries.

#### Scenario: Vehicle records
- **WHEN** the time interval is valid and maxNum is absent
- **THEN** issue one signed POST for page 1 of size 1000 and decode the nested data string

#### Scenario: Unsafe response
- **WHEN** a vendor echoes the body signature or returns malformed data
- **THEN** reject the response without disclosing authentication material

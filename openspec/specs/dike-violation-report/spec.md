# dike-violation-report Specification

## Purpose

天源迪科非机动车违法上报需要独立写实例。

只对明确成功编码 200 或 0 返回成功。未知编码、断连与格式错误均不重放。不回显厂商原文。

## Requirements

### Requirement: Single violation report
Web SHALL send a single projected report to the configured Dike endpoint.

#### Scenario: Required fields supplied
- **WHEN** an authorized caller sends a complete event
- **THEN** apply vendor field names and return no business data on success

#### Scenario: Uncertain write
- **WHEN** the server closes the connection without a result
- **THEN** fail without repeating the request

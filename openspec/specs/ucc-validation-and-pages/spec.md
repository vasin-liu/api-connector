# ucc-validation-and-pages Specification

## Purpose

UCC 令牌有效性与人员组织查询可独立于令牌签发运行。

固定目标，保留 TLS 校验，表单逐值编码，失败响应不暴露上游原文。部署须禁记完整入站查询串。

## Requirements

### Requirement: UCC reads
Web SHALL validate the supplied subject token without returning any vendor token and map UCC directory pages.

#### Scenario: Token validation
- **WHEN** UCC accepts a validation form
- **THEN** return only boolean true

#### Scenario: Page
- **WHEN** a successful page contains rows and metadata
- **THEN** map start to current and project the expected fields

#### Scenario: Rejection
- **WHEN** the vendor rejects a request
- **THEN** report a failure without exposing its raw response

# gaode-grid-and-area-create Specification

## Purpose

高德网格计算、自定义区域创建同时要求查询串签名和 JSON userKey。旧客户端会覆盖调用方的 userKey。

## Requirements

### Requirement: Signed map body credentials
Web SHALL support grid calculation and area creation using two disabled-by-default instances with explicit query and JSON body credential references.

#### Scenario: Bound key
- **WHEN** the caller supplies a forged userKey
- **THEN** send the configured key through the body sink and sign only the server query credentials

#### Scenario: Unknown create outcome
- **WHEN** the upstream creation request fails
- **THEN** fail without automatic replay

#### Scenario: Credential isolation
- **WHEN** a deployment reuses the gateway token as an upstream key
- **THEN** reject startup

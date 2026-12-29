# idps-congestion-details Specification

## Purpose

旧控制器按 success 判断并在失败时保留厂商 code。

沿用 IDPS 的四参数排序签名和五字段 DTO。缺失错误码时按网关失败处理。

## Requirements

### Requirement: idps-congestion-details
Web SHALL preserve the upstream failure code for the signed congestion detail query.

#### Scenario: Failed query
- **WHEN** success is false with a numeric vendor code
- **THEN** return that code without disclosing upstream data

#### Scenario: Successful query
- **WHEN** all four parameters are provided
- **THEN** sign sorted parameters and return only the five detail fields

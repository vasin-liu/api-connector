# huadu-device-status Specification

## Purpose

花都设备状态查询保留交易号、来源和分页。

沿用 BasePageVO 正数规则，缺省 1 和 10。成功无数据显式失败。固定部署源站，禁用自动重放。

## Requirements

### Requirement: Huadu device status
Web SHALL forward projected page filters with the transaction envelope and preserve the vendor result code.

#### Scenario: Nonpositive pagination
- **WHEN** current or size is nonpositive
- **THEN** use the corresponding legacy default of 1 or 10

#### Scenario: Missing successful list
- **WHEN** the upstream indicates success without data
- **THEN** fail explicitly

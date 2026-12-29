# autonavi-batch Specification

## Purpose

AutoNavi 的 17 条查询与高德交通共享签名规则，响应包装和分页不同。

仅使用本类非空字段。分页参数按旧 BasePageVO 处理，totalPage 映射 total。关闭自动重放。

## Requirements

### Requirement: autonavi-batch
Web SHALL preserve the 17 AutoNavi POST paths and issue one signed GET per accepted request.

#### Scenario: List
- **WHEN** the upstream returns code zero
- **THEN** return the projected list in the legacy success envelope

#### Scenario: Page
- **WHEN** current or size is absent or nonpositive
- **THEN** use defaults 1 and 10 respectively and preserve totalPage as total

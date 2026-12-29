# shuyun-events Specification

## Purpose

数运事件使用 SM3 请求头，列表绑定表单参数，分页和处置接收 JSON。

复用引擎 SM3 管线。列表按旧控制器的模型属性绑定，分页包装 condition，核对外层和内层错误。处置单独部署开关及令牌。

## Requirements

### Requirement: Signed events
The service SHALL sign event queries and isolated completion requests with deployment credentials and fresh timestamp and nonce.

#### Scenario: Page
- **WHEN** the caller posts a filter without paging fields
- **THEN** request page 1 of size 10 and translate nested records and total

#### Scenario: Failed completion
- **WHEN** the upstream returns 503 for a completion
- **THEN** fail without replaying or returning credentials

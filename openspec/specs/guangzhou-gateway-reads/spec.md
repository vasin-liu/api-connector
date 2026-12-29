# guangzhou-gateway-reads Specification

## Purpose

广州停车登录只返回布尔值，天气预报依赖同一网关的 XML 响应。

两个实例独立授权。禁用 XML 外部实体及 DTD。日期和时分精确匹配，区域包含匹配。上游异常显式失败。

## Requirements

### Requirement: Guangzhou gateway responses
Web SHALL isolate gateway credentials and project the legacy response.

#### Scenario: Parking login
- **WHEN** a valid token and lifetime are returned
- **THEN** return only a boolean success value

#### Scenario: Forecast
- **WHEN** a valid forecast is returned
- **THEN** select F12 through hour 12 in Shanghai and L12 thereafter and apply request filters

#### Scenario: Malformed XML
- **WHEN** XML contains a DTD or lacks valid content
- **THEN** reject the reply without resolving external entities

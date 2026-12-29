# meiya-resources Specification

## Purpose

美亚资源服务和 OAuth 令牌服务可位于不同源站。

沿用引擎会话，限定部署指定的登录源与协议固定资源路径。按原协议注入三种零信任头和授权头。错误不能伪装成空列表。

## Requirements

### Requirement: meiya-resources
Web SHALL use a trusted login origin and fixed resource paths and keep session material private.

#### Scenario: Resource query
- **WHEN** an authorized caller requests a resource
- **THEN** send the legacy token and task headers only to the business endpoint and map the result

#### Scenario: Token rejection
- **WHEN** login fails
- **THEN** send no business request and expose no credentials

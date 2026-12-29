# support-vehicle-gps Specification

## Purpose

保障车辆位置查询依赖内部会话，调用方无需获取厂商令牌。

复用引擎 SM3、SM4 和会话流程。未登录探测在本地触发认证，只有带签名的查询上网。固定同源双路径，两组应用参数单独配置。会话缓存一分钟，401 最多重放一次读取。

## Requirements

### Requirement: Protected GPS query
Web SHALL bind plateNo to an authenticated read and keep vendor credentials internal.

#### Scenario: First read
- **WHEN** an authorized caller supplies a plate number
- **THEN** authenticate internally before transmitting a signed JSON query and return projected GPS records

#### Scenario: Invalid grant or query
- **WHEN** authentication fails or the vendor returns malformed data
- **THEN** fail without synthesizing an empty list or exposing secrets

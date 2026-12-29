# huawei-source-list Specification

## Purpose

华为源编码列表从本地实例配置读取，不需要厂商登录。

按部署清单顺序读取，令牌授权，配置缺失或非法时启动失败。默认关闭。

## Requirements

### Requirement: Local Huawei source list
Web SHALL expose only ordered source identifiers to authorized readers without network access.

#### Scenario: Configured sources
- **WHEN** a reader requests GET /huawei/getCode3rdList
- **THEN** return the configured codes as a bare JSON array

#### Scenario: Missing configuration
- **WHEN** enabled without a valid list or reader token
- **THEN** refuse startup

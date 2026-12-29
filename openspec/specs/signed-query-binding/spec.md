# signed-query-binding Specification

## Purpose

高德的字段名与排序规则散落在绑定和校验代码中。

用不可变配置限制参数名称和冲突。自然序拼接原始值，运行时计算 HMAC-SHA256 后编码，启动时校验模板和密钥引用。

## Requirements

### Requirement: signed-query-binding
Web SHALL derive signed GET query names from a trusted profile and reject collisions before serving requests.

#### Scenario: Renamed query fields
- **WHEN** a second profile declares distinct key, timestamp and digest names
- **THEN** sign the original values in key order using those names and exclude the digest

#### Scenario: Invalid alias
- **WHEN** a business parameter collides with an authentication name
- **THEN** reject the catalog at startup

# tuqiang-position-reads Specification

## Purpose

途强当前定位和轨迹使用同一表单接口，通过 method 区分请求。

部署端指定固定源站和单一路径。传输前组装表单，签名按旧端忽略空值。会话缓存一分钟，过短授权失败。

## Requirements

### Requirement: 位置查询会话
Web SHALL 固定授权和业务方法名，仅发送部署凭据和投影后的查询字段。

#### Scenario: 最新位置
- **WHEN** 传入设备号
- **THEN** 发送签名表单并固定地图类型 GOOGLE

#### Scenario: 登录拒绝
- **WHEN** 授权无效
- **THEN** 不发送业务请求

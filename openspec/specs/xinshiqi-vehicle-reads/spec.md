# xinshiqi-vehicle-reads Specification

## Purpose

新石器车辆查询需要内部授权与签名。

使用秒级时间和两位随机数按旧协议签名，令牌缓存一分钟。不足一分钟时明确失败。

## Requirements

### Requirement: 新石器车辆读取
Web SHALL 使用固定认证目标和业务签名，隔离客户端密钥。

#### Scenario: 最新状态
- **WHEN** 提交 VIN 列表
- **THEN** 上游仅收到 VIN 数组，不传调用方认证参数

#### Scenario: 上游失败
- **WHEN** 返回业务错误
- **THEN** 不返回空成功

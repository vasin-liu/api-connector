# authenticated-vendor-web Specification

## Purpose

通过现有签名执行管线提供受控的海康剩余车位查询，在宿主中隔离调用令牌和厂商凭据，确保实际发送字节与签名依据一致。

## Requirements

### Requirement: 实例隔离
宿主 SHALL 在启用时要求独立的 AppKey、AppSecret 和调用令牌，不使用运行时默认凭据，不转发调用方认证头。

#### Scenario: 缺少密钥
- **WHEN** 启用实例时 AppSecret 缺失或为空
- **THEN** 启动失败且不访问厂商

#### Scenario: 多实例
- **WHEN** 不同实例提交相同操作
- **THEN** 每个实例仅以自身凭据签名，错误调用令牌不触发发送

### Requirement: 签名和重放
宿主 SHALL 为 POST /hikvision/park/remainSpaceNum 使用实际正文摘要、动态时间戳和 nonce，通过 V2.7 执行签名，仅发送一次。

#### Scenario: 正常查询
- **WHEN** 授权用户提交含特殊字符的 parkSyscode
- **THEN** 本地接收方可根据收到的字节和头独立验证签名，返回旧 DTO 数组

#### Scenario: 上游失败
- **WHEN** 厂商鉴权失败、服务异常或响应超时
- **THEN** 不自动重发，响应不泄露密钥或签名

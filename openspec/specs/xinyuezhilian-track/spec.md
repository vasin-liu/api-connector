# xinyuezhilian-track Specification

## Purpose

芯跃智联轨迹查询要求签名覆盖实际发送的 JSON。

对编码后的 UTF-8 字节签名后直接发送同一正文。失败不得伪装成无记录。

## Requirements

### Requirement: 轨迹正文签名
Web SHALL 对实际请求正文及服务端头进行签名。

#### Scenario: 查询成功
- **WHEN** 提交定位类型和设备号
- **THEN** 只向固定路径发送签名请求并过滤未知响应字段

#### Scenario: 厂商失败
- **WHEN** 上游返回非成功状态
- **THEN** 不返回空成功

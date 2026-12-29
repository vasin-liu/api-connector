# baidu-map-web-pilot Specification

## Purpose

通过独立 Web 宿主承接百度地图建议查询，使旧调用方保持原请求和结果结构，并在离线环境核对实际 HTTP 编码、凭据隔离与上游异常。

## Requirements

### Requirement: 单实例访问
宿主 SHALL 校验调用方身份并通过 ApiClient 使用受控地址、服务端 ak 和固定参数调用建议接口。

#### Scenario: 未授权访问
- **WHEN** 缺少有效调用凭证
- **THEN** 拒绝且无出站请求

#### Scenario: 正常查询
- **WHEN** 授权调用 GET /map/suggestion 并传入中文、空格与加号
- **THEN** 上游解码得到原值及 city_limit=true、output=json，调用方无法覆盖 ak

### Requirement: 兼容返回
宿主 SHALL 保持样例的字符串业务码、消息、时间戳与列表，并隔离内部错误。

#### Scenario: 业务结果
- **WHEN** 上游返回整数状态零或非零
- **THEN** 分别返回业务码 200 或 400，保留消息和可用结果

#### Scenario: 无效输入
- **WHEN** 缺失参数或传入空值
- **THEN** 本地拒绝且不访问厂商

#### Scenario: 超时
- **WHEN** 上游超过实例超时
- **THEN** 请求终止并返回 HTTP 504，不泄露凭据

# public-service-query-post Specification

## Purpose

公共服务的摘要和签名校验入口使用 GET，旧客户端向固定厂商路径发 POST，业务参数全部放在 URL 中。现有 JSON 对象请求无法表示旧客户端发送的字面量 null。

## Requirements

### Requirement: 按查询参数构造固定请求
Web SHALL 以授权 GET 调用两个公共服务入口，向固定源站发送一次 JSON null POST，仅转发声明的查询参数。

#### Scenario: 校验结果为否
- **WHEN** checkSign 的 origin 与 sign 参数齐全，厂商以 OpCode 0 返回 Data false
- **THEN** 在成功结果中保留布尔 false，查询值编码一次

#### Scenario: 摘要
- **WHEN** hash 提供 origin 并收到成功响应
- **THEN** 将厂商返回的文本摘要和消息交给调用方

#### Scenario: 拒绝请求
- **WHEN** 网关令牌无效或必填参数缺失
- **THEN** 不访问上游

#### Scenario: 失败或异常响应
- **WHEN** 厂商拒绝操作或返回错误类型
- **THEN** 返回失败并丢弃数据，不重复发送请求

# resource-platform-reads Specification

## Purpose

资源平台既提供鉴权目录和数据表查询，也有不加业务令牌的交通数据。两者必须隔离，避免把目录令牌发往不需要登录的路径。

## Requirements

### Requirement: 目录和资源表
Web SHALL 仅将部署凭据用于固定登录路径，并在目录查询前建立引擎会话。

#### Scenario: 授权访问目录
- **WHEN** 授权客户端读取目录树、表、字段、查询 API 或下载元信息
- **THEN** 用 x_auth_token 查询固定路径，复用同一操作的会话并投影字段

#### Scenario: 默认分页
- **WHEN** 调用方只传数据表 id 查询数据
- **THEN** 发送包含 Id、PageNum 1 和 PageSize 10 的 JSON 对象并返回分页数据

#### Scenario: 失效与失败
- **WHEN** 上游拒绝登录、回显凭据或返回错误
- **THEN** 返回失败，不泄露凭据，不将失败转换成空集

### Requirement: 交通查询
Web SHALL 隔离交通查询与目录凭据。

#### Scenario: 排名、热力和流量
- **WHEN** 授权客户端查询交通数据
- **THEN** 只发送声明的参数，禁止转发网关认证和目录令牌

#### Scenario: 拒绝请求
- **WHEN** 入口身份无效或缺失必填字段
- **THEN** 不登录也不查询

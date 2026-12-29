# web-operation-binding Specification

## Purpose

将受控的兼容查询路径绑定到宿主实例和已发布协议，支持同类操作在不编写专用控制器的情况下复用执行、鉴权和响应投影。

## Requirements

### Requirement: 注册与隔离
宿主 SHALL 仅执行已注册操作，启动时拒绝重复路由、未知实例及保留变量覆盖。

#### Scenario: 非法绑定
- **WHEN** 两项绑定使用同一入口
- **THEN** 启动失败

#### Scenario: 请求尝试覆盖实例
- **WHEN** 请求携带额外 ak 或 baseUrl
- **THEN** 仅使用实例提供的地址和密钥

### Requirement: 驾车查询
宿主 SHALL 复用建议查询的鉴权与错误处理，支持 GET /map/driving。

#### Scenario: 成功
- **WHEN** 授权请求提供 origin 和 destination
- **THEN** 请求 /directionlite/v1/driving 并按旧 DTO 投影结果对象及路线数组

#### Scenario: 参数异常
- **WHEN** 必填参数缺失或为空
- **THEN** 不访问上游，缺参返回 HTTP 400，空值返回对应中文业务错误

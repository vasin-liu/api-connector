# web-http-mapping Specification

## Purpose

为不同厂商的查询接口提供受控的 GET 和 POST 请求构造及响应解释机制，保留数据类型并在发布时识别绑定和协议的不一致。

## Requirements

### Requirement: 声明式输入
宿主 SHALL 按方法和路径注册，仅读取声明的路径、查询、请求头和 JSON 输入，保持凭据隔离且禁止自动重发 POST。

#### Scenario: 结构化请求
- **WHEN** 授权客户端以 POST 提交含数组、数字和布尔值的对象
- **THEN** 按配置传入引擎，正确编码 URI、保留头值与 JSON 类型，不向厂商传递调用令牌或内部标识

#### Scenario: 非法输入
- **WHEN** 请求缺少必填字段或 JSON 畸形
- **THEN** 本地拒绝，不发起出站调用

### Requirement: 响应与配置
宿主 SHALL 根据配置的状态路径、成功值、数据路径及消息路径转换结果，启动时校验协议 ID、方法、凭据和变量引用。

#### Scenario: 不同厂商
- **WHEN** 上游返回配置的成功值或业务失败值
- **THEN** 分别提取对应数据或错误消息，沿用字符串业务码

#### Scenario: 协议漂移
- **WHEN** 注册的操作与 YAML 定义 ID 或必填变量不一致
- **THEN** 启动失败并指出操作

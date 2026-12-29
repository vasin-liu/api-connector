## ADDED Requirements

### Requirement: 两条只读 POST
Web SHALL 保持资源平台两个读取的入口拼写和权限隔离。

#### Scenario: 共享列表
- **WHEN** 授权客户端提交关键字和分页信息
- **THEN** 以 pageNum、pageSize 和 keyword 请求共享列表，保留分页结果，禁止转发认证

#### Scenario: 相位信息
- **WHEN** 授权客户端提交设备和区划列表
- **THEN** 向固定相位路径发送一次 GET，以逗号连接数组并使用独立 token 头，映射灯组详情

#### Scenario: 无效请求
- **WHEN** 入口身份无效或输入结构不合法
- **THEN** 不访问厂商

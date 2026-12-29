# resource-platform-post-reads Specification

## Purpose

共享配置分页和信号相位查询使用 POST 入口，仍属于只读操作，且复用资源平台源站。

RES_TRAFFIC 发送已投影的关键字和长整型分页字段。RES_PLATFORM 复用已有会话，只有信号相位路径使用 token，省略空筛选，设备编号和区划数组用逗号连接。通过固定协议校验区分两种头。

## Requirements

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

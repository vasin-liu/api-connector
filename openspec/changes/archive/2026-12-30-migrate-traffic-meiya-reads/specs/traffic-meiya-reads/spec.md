## ADDED Requirements

### Requirement: 卡口会话和读取
Web SHALL 固定授权路径、令牌头和业务请求，保留响应码。

#### Scenario: 登录失败
- **WHEN** keyCheck 未返回成功码与非空令牌
- **THEN** 不访问业务接口

#### Scenario: 流量读取
- **WHEN** 传入合法毫秒时间戳
- **THEN** POST 数值时间戳和可选 queryKey

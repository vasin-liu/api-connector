# public-service-user-reads Specification

## Purpose

旧公共服务的两条只读查询不依赖 Cookie 和本地数据库，能够独立切换到固定的用户服务源站。

使用独立默认关闭的 PUBLIC_READS 实例，仅允许已授权的内部调用方访问固定源站。存在性查询返回动态布尔映射。证件查询按 SysManageUser 的六个字段转换大小写。OpCode 不为 0 时丢弃数据并返回失败。缺少有效上游状态则拒绝响应。

## Requirements

### Requirement: 公共用户查询
Web SHALL 在验证网关令牌后向固定用户服务发送一次 GET，隔离调用方凭据和非业务参数。

#### Scenario: 用户存在性
- **WHEN** 调用 isExistUser 并传入 userCodes
- **THEN** 仅发送 codes，并在 OpCode 为 0 时返回以用户编码为键的布尔映射

#### Scenario: 证件查询
- **WHEN** 调用 getUserInfoByIdCard 并传入 idCard
- **THEN** 将 Data 中的用户记录限定为 userCode、userName、deptCode、deptName、telephone、idCard

#### Scenario: 身份或输入无效
- **WHEN** 网关令牌无效或必填参数缺失
- **THEN** 拒绝请求且不访问用户服务

#### Scenario: 上游失败
- **WHEN** 上游 OpCode 非 0 或响应形状无效
- **THEN** 返回失败并丢弃用户数据，不重放请求

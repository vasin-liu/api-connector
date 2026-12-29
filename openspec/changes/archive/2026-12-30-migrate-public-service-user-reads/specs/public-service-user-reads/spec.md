## ADDED Requirements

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

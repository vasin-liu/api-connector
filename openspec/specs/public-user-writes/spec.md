# public-user-writes Specification

## Purpose

迁移公服用户新增和更新。

与密码写入共用请求私有正文和双状态判断。更新时间按上海时区格式化。

SysManageAddUserDTO 使用 JSONField 字段别名，旧更新异常后 PUT。

## Requirements

### Requirement: 公服账户写入
Web SHALL 将账户 DTO 映射至固定端点，仅发送一次。

#### Scenario: 结果未知
- **WHEN** 写入后响应解析失败
- **THEN** 报错且不重放

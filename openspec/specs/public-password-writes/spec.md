# public-password-writes Specification

## Purpose

接管公服修改和重置密码。

分别部署令牌。密码只在请求私有载荷中传递，禁止记录参数。

PublicServiceClient 首次 POST，异常再 PUT。

## Requirements

### Requirement: 公服密码单次写入
Web SHALL 隔离修改与重置权限并仅发送一次 POST。

#### Scenario: 结果未知
- **WHEN** 返回不可解析的响应
- **THEN** 报错且禁止 PUT 重发

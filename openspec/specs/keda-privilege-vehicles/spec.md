# keda-privilege-vehicles Specification

## Purpose

旧科达特权车接口使用不同上游方法和两种响应信封。

分实例部署，各自鉴权。仅使用固定上游请求方法、路径和字段白名单。

## Requirements

### Requirement: 特权车辆兼容入口
Web SHALL 校验分页与写入必填项，使用服务端账号登录后仅向固定路径发送 jwt-token。

#### Scenario: 编辑和删除
- **WHEN** 通过入口鉴权且请求合法
- **THEN** 编辑用 PUT，删除用 DELETE，均携带 JSON 且禁止自动重放

#### Scenario: 分页查询
- **WHEN** pageSize 不在 1 至 1000
- **THEN** 拒绝且不访问上游

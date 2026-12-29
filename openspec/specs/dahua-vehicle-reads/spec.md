# dahua-vehicle-reads Specification

## Purpose

大华车辆检索和违法计数需要先完成双阶段登录。

复用引擎既有五段摘要和会话。先登录再发送查询。带 method 或非 MD5 的挑战停止。请求按 DTO 过滤，检索默认 1/1000。缺少 code 时要求存在业务数据。

## Requirements

### Requirement: Vehicle queries
The service SHALL authenticate before vehicle reads and keep credentials and tokens off the caller response.

#### Scenario: Supported challenge
- **WHEN** the login endpoint returns an MD5 challenge with no method
- **THEN** complete the challenge and send the token only to the configured business route

#### Scenario: Unknown challenge
- **WHEN** the challenge specifies another method
- **THEN** abort before the second login request and business request

### Requirement: Explicit JSON body fields
A JSON codec step SHALL limit its body to the ordered execution variables named by input.fields when present.

#### Scenario: Extra execution state
- **WHEN** credentials and business inputs share the execution scope
- **THEN** only the named login fields may reach the authorization endpoint

#### Scenario: Invalid fields
- **WHEN** a selection is empty, duplicated, missing or combined with input.object
- **THEN** fail before dispatch

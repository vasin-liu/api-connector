# local-health Specification

## Purpose

旧部署用 GET /healthz 判断进程是否存活。

使用本地 GET 路由，返回 200、处理成功和毫秒时间戳。不需调用方凭据，不访问第三方。

## Requirements

### Requirement: Local liveness
The host SHALL answer GET /healthz independently of enabled vendor profiles.

#### Scenario: Disabled vendors
- **WHEN** an unauthenticated liveness probe arrives with all vendors disabled
- **THEN** return a successful timestamped envelope with no data or vendor request

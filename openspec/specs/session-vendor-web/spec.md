# session-vendor-web Specification

## Purpose

为九识只读轨迹查询提供按实例隔离的登录流程，支持动态过期、并发刷新、Cookie 与一次受控重放，避免调用方处理上游凭据。

## Requirements

### Requirement: 登录和缓存
宿主 SHALL 首次查询前登录，按 expiresAfter 秒缓存 token，隔离不同实例，遵守 Cookie 范围。

#### Scenario: 并发首次查询
- **WHEN** 多个请求同时进入同一实例
- **THEN** 共享一个登录结果，后续业务请求使用该代 token

#### Scenario: 到期
- **WHEN** 登录返回的有效期已结束
- **THEN** 先刷新再发送查询

### Requirement: 受控重放
宿主 SHALL 仅在明确的 HTTP 401 后对只读查询重放一次，登录失败、超时或非认证错误不得引发额外业务重放。

#### Scenario: 再次拒绝
- **WHEN** 刷新后仍返回 401
- **THEN** 停止并返回脱敏错误

#### Scenario: 兼容查询
- **WHEN** 调用 POST /jiushi/getTrackList
- **THEN** 将 beginTime 转为 startTime，成功投影轨迹数组，业务失败保留旧服务错误包装

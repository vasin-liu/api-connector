## Why
旧公共服务的两条只读查询不依赖 Cookie 和本地数据库，能够独立切换到固定的用户服务源站。

## What Changes
- 接入用户存在性和按证件查询，保留入口路径，禁止转发网关认证和未声明参数。
- 上游业务失败时丢弃 Data，避免将失败包装为成功查询。

## Capabilities
### New Capabilities
- `public-service-user-reads` 处理两条公共服务查询。

## Impact
Web 注册、协议资源、回环测试和迁移台账。

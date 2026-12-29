## Why
资源平台既提供鉴权目录和数据表查询，也有不加业务令牌的交通数据。两者必须隔离，避免把目录令牌发往不需要登录的路径。

## What Changes
- 接入目录树、资源表列表和详情、字段、查询接口、下载元信息和表数据七条 GET 入口。
- 独立接入客流排行、搜索排行、热力和卡口流量四条 GET。

## Capabilities
### New Capabilities
- `resource-platform-reads` 两类资源平台读取和部署凭据管理。

## Impact
Web 认证绑定、协议、结果映射、回环测试及迁移台账。

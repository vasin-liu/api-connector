## Why
高德开放平台与交通服务使用独立密钥。区域路况以 GZIP 返回，事件接口还需按旧枚举增加类型名称。

## What Changes
接入矩形路况、周边搜索、事件查询和两条区域路况读取。仅部署配置提供认证字段。

## Capabilities
### New Capabilities
- `gaode-open-and-state-reads` 支持高德开放平台密钥查询、事件投影和压缩路况。

## Impact
Web 入口、配置、协议约束、解压和契约回归。

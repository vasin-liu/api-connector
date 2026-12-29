## Why
高德网格计算、自定义区域创建同时要求查询串签名和 JSON userKey。旧客户端会覆盖调用方的 userKey。

## What Changes
为这两条 POST 复用排序签名并以 API 作用域 BODY sink 写入服务端密钥。为写操作使用独立、默认关闭的实例。

## Capabilities
### New Capabilities
- `gaode-grid-and-area-create` 支持网格计算与自定义区域创建。

## Impact
Web 凭据别名、协议校验、投影、测试与部署配置。

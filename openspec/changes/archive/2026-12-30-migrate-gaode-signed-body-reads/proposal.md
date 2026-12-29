## Why
高德实时拥堵、历史拥堵和城市流量的上游为 JSON POST，旧客户端只对认证参数签名。拥堵回放沿用已支持的 GET 签名。

## What Changes
复用排序签名配置，为三条上游 POST 增加严格字段白名单，迁移上述四条读操作。

## Capabilities
### New Capabilities
- `gaode-signed-body-reads` 支持认证参数签名与业务体分离。

## Impact
Web 协议校验、输入类型校验、高德协议组和本地契约测试。

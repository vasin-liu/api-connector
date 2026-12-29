## Why
花都地图先分页获取子资源地址，再逐条读取要素。旧客户端可把凭据拼到调用方提供的任意地址，需要在新宿主将目标限定到固定的地图服务。

## What Changes
- 提供旧 getFeatures、getFeatureInfo 两条 GET 入口。
- 独立管理地图令牌，检查数据源、数据集、索引范围和子资源地址。

## Capabilities
### New Capabilities
- `huadu-map-features` 花都地图列表与单要素只读查询。

## Impact
Web 实例和协议、查询绑定、结果映射、回环测试、迁移台账。

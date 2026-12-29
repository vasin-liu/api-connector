## Why
海康资源、监控点、在线编码设备、发布终端和订阅信息查询使用同一签名协议。现有车位查询未覆盖分页和按设备类型转换。

## What Changes
增加七条独立开关下的只读入口，保留签名字节和原路径。支持空对象签名、设备类型白名单和页码转换。

## Capabilities
### New Capabilities
- `hikvision-artemis-reads` 对照旧客户端迁移七条查询。

## Impact
Web 目录、协议校验、分页响应、测试和部署配置。无新增依赖。

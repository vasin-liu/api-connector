# Proposal

## Why

427 条静态映射尚无 Web 候选。先用百度地图建议查询验证既有 SDK 契约和引擎在真实 HTTP 边界上的表现。

## What Changes

增加可运行的 Spring Boot 宿主、单实例固定路由、离线双端 HTTP 测试和试点回退说明。

## Capabilities

### New Capabilities

- `baidu-map-web-pilot` 提供隔离凭据的建议查询兼容入口。

### Modified Capabilities

无。

## Impact

新增 Maven 模块，沿用 ApiClient。旧服务和 DataSync 保持原状，无生产切流。

# Proposal

## Why
427 条静态映射已有 5 项独立试点。百度交通的 22 条 GET 共用静态 AK 和结果包装，可验证批量迁移的复用成本。

## What Changes
按实例拆分操作资源，复用 map-key，在独立且默认关闭的实例接入百度交通只读操作。补齐可选查询、默认值和分页字段兼容。提供逐接口离线验收和迁移记录。

## Capabilities

### New Capabilities
- `traffic-query-batch` 百度交通查询兼容及批次验收。

### Modified Capabilities
无。保留原有五个接口及启用方式。

## Impact
Web 配置、通用映射和测试，必要时扩展运行时可选查询。无生产切流。

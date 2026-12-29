## Why
路口概览在 HTTP 200 时读取 Data，六条入口需要查询参数转 JSON。

## What Changes
迁移 11 条路口概览 GET 查询，支持 GET 转 JSON POST、列表、计数、趋势和分页。

## Capabilities
### New Capabilities
- `crossing-overview` 迁移 11 条路口概览 GET 查询，支持 GET 转 JSON POST、列表、计数、趋势和分页。

## Impact
Web、协议资源、离线测试和内部规格。

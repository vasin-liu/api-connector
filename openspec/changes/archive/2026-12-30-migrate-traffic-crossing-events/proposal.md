## Why
旧 TrafficCrossingController 与概览共用 BigDataClient，三条事件查询的入口参数和响应 DTO 仍有差异。

## What Changes
为 CROSSING 增加统计、排行、最新事件三条 GET，复用固定上游与受保护入口。

## Capabilities
### New Capabilities
- `traffic-crossing-events` 支持事件统计、排行和分页查询。

## Impact
Web 路口绑定、协议目录、台账和本地桩测试。

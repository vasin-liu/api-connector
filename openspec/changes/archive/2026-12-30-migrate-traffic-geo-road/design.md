## Context
TrafficClient 与 IdpsClient 使用相同签名，部署参数独立。
## Goals / Non-Goals
仅查路段，不开放通用转发。
## Decisions
部署前缀 trafficgeo，别名按 GeoToRoadDTO 映射，失败保留业务码。
## Risks / Trade-offs
坐标只用测试值。禁用本实例回退旧入口。

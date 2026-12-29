# traffic-geo-road Specification

## Purpose

交通基座坐标查路段使用独立账号。

部署前缀 trafficgeo，别名按 GeoToRoadDTO 映射，失败保留业务码。

## Requirements

### Requirement: 坐标路段查询
Web SHALL 使用独立交通基座账号签名，固定路段查询目标。

#### Scenario: 成功
- **WHEN** 传入 dzzb
- **THEN** 返回 DTO 字段，过滤额外字段

#### Scenario: 业务失败
- **WHEN** success 为 false
- **THEN** 保留失败码且不返回错误数据

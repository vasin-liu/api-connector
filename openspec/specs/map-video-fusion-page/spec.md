# map-video-fusion-page Specification

## Purpose

地图服务视频融合分页尚未接入。

固定 GET 目标，禁止重放。投影记录字段和 fusedParam 对象，拒绝缺失列表。

## Requirements

### Requirement: Video fusion query
Web SHALL forward only nonempty declared filters and preserve the returned page.

#### Scenario: Valid response
- **WHEN** the map service returns status 200 and records
- **THEN** preserve pagination and nested fusion parameters

#### Scenario: Bad records
- **WHEN** a successful page lacks records
- **THEN** fail explicitly

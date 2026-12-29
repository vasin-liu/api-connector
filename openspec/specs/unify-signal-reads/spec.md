# unify-signal-reads Specification

## Purpose

原方纬试点仅覆盖调度，剩余读查询含空请求体、路径参数和 GeoJSON。

把站点路径和空请求转换为 JSON，GeoJSON 提取经纬度，沿用 code、msg、obj/data 规则。排除登录与信控写操作。

## Requirements

### Requirement: unify-signal-reads
Web SHALL translate six legacy signal reads into vendor JSON POST operations.

#### Scenario: Site phase
- **WHEN** the site code is supplied as a path parameter
- **THEN** send it as siteCode without passing through other inputs

#### Scenario: Empty route
- **WHEN** route coordinates are empty
- **THEN** return local success without a vendor call

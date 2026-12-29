# signal-optimization Specification

## Purpose

信号优化和模型服务使用两个独立源站，包含有副作用的推送。

保留厂商业务码和成功序号，JSON 按字段约束投影，状态查询为 GET。仅使用本地桩，推送不重放。

## Requirements

### Requirement: signal-optimization
Web SHALL bind seven signal operations, keeping site application independently disabled and non-replayable.

#### Scenario: Optimize
- **WHEN** the vendor sends a successful list
- **THEN** generate one sequence per item and preserve the business code

#### Scenario: Apply
- **WHEN** the write instance is enabled and the request is authorized
- **THEN** send one POST with the approved siteCodes field and never replay

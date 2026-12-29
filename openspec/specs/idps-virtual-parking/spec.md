# idps-virtual-parking Specification

## Purpose

虚拟停车场列表与已接入 IDPS 共享签名协议。

复用 IDPS 签名实例，无查询串，缺失列表显式失败。

IdpsController 使用空 TreeMap 查询常驻停车场。

## Requirements

### Requirement: Virtual parking list
Web SHALL sign a fixed GET with an empty parameter set.

#### Scenario: Parking data
- **WHEN** IDPS returns a successful list
- **THEN** return parkId, parkName, parkPeroid and parkDays

#### Scenario: Upstream failure
- **WHEN** IDPS rejects the query
- **THEN** return a failure without fabricating an empty list

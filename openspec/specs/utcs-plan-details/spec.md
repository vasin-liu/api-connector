# utcs-plan-details Specification

## Purpose

信控方案需要同时读取计划、阶段和车道。

固定两份协议，第二次请求由服务端发起。两份结果均有效才返回。阶段和车道按旧 DTO 字段白名单转换。

## Requirements

### Requirement: UTCS plan composition
Web SHALL combine plan and stage reads for the same site.

#### Scenario: Both reads succeed
- **WHEN** an authorized xinKong request identifies one site
- **THEN** return projected plans and one phase per lane in source order

#### Scenario: Missing stage data
- **WHEN** the second read fails or lacks its lane collection
- **THEN** fail the whole operation without replay

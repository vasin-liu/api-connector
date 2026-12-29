# resource-share-update Specification

## Purpose

旧资源平台共享开关更新需要独立写权限。

独立写实例，默认关闭。空投影拒绝，状态缺失显式失败，明确业务拒绝返回 false。任何不确定写入不重放。

## Requirements

### Requirement: Single share update
Web SHALL issue at most one resource sharing update with only declared fields.

#### Scenario: Explicit status
- **WHEN** the platform returns a valid statusCode
- **THEN** return true only for 200 and false for an explicit rejection

#### Scenario: Unknown outcome
- **WHEN** the transport fails or the response lacks a valid status
- **THEN** fail without retry

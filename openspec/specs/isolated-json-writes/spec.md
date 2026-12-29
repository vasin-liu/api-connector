# isolated-json-writes Specification

## Purpose

自定义区域和信号控制需要独立授权与不可重放策略。

分离实例与入口令牌。过滤请求和响应字段，保留旧 flagView。失败或未知结果不自动重放。

## Requirements

### Requirement: Isolated JSON writes
Web SHALL authorize the area and signal writes independently and never replay an ambiguous result.

#### Scenario: Missing subject
- **WHEN** a caller omits subjectId on area creation
- **THEN** use the legacy subject default

#### Scenario: Flag response
- **WHEN** the signal response has a false flag
- **THEN** return the successful Chinese flag label

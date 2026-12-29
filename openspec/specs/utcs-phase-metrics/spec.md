# utcs-phase-metrics Specification

## Purpose

补齐统一信控相位统计读取。

固定 getstrategiccycle，时间按上海本地时间解析，结束时间另输出十四位数字。非法时间显式失败。

## Requirements

### Requirement: UTCS strategic cycle projection
Web SHALL post the requested sites and time window once and map phase metrics.

#### Scenario: Stage end
- **WHEN** a row contains stageJssj
- **THEN** derive statTime from the local date and time

#### Scenario: Malformed time
- **WHEN** a supplied stage date is invalid
- **THEN** fail without returning partial data

# schedule-timetables Specification

## Purpose

旧运行计划查询支持两种不同的上游协议。

共用入站令牌，两个固定源站与独立执行器。云创未配置时拒绝该分支。上游失败明确返回失败。

## Requirements

### Requirement: Schedule dispatch
Web SHALL dispatch the authorized schedule query only to a configured source.

#### Scenario: UTCS day plan
- **WHEN** xinKong returns a day plan
- **THEN** map its schedule type and split each time interval

#### Scenario: Weekly alternatives
- **WHEN** yunChuang returns multiple entries for a weekday
- **THEN** sort by start time and wrap the final interval to the first start

#### Scenario: Unknown source
- **WHEN** the source is unknown or unavailable
- **THEN** do not contact another source

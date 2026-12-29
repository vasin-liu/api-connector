## ADDED Requirements

### Requirement: 基础路网路口查询
Web SHALL 生成跟踪头，固定上游和字段。

#### Scenario: 返回非空列表
- **WHEN** 上游 data 含路口
- **THEN** 返回投影后的路口列表

#### Scenario: 空列表
- **WHEN** 上游返回空列表
- **THEN** 不返回成功，优先采用 msg 然后 message

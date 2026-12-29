## ADDED Requirements

### Requirement: 操作日志受理
Web SHALL 对有效事件异步投递一次，仅以布尔值表示受理。

#### Scenario: 缺少操作描述
- **WHEN** reqDesc 为空
- **THEN** 返回 false 且无出站请求

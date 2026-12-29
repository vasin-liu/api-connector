## ADDED Requirements

### Requirement: 公服票据查询
Web SHALL 按请求单次使用票据，分别返回校验结果和用户标识。

#### Scenario: 票据回显
- **WHEN** 厂商回显完整票据
- **THEN** 拒绝响应且不重试

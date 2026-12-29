## ADDED Requirements

### Requirement: 公服账户写入
Web SHALL 将账户 DTO 映射至固定端点，仅发送一次。

#### Scenario: 结果未知
- **WHEN** 写入后响应解析失败
- **THEN** 报错且不重放

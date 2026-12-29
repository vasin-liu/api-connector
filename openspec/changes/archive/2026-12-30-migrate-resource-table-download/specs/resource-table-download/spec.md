## ADDED Requirements

### Requirement: 资源表附件
Web SHALL 对固定资源表端点携带内部授权并返回准确字节。

#### Scenario: 缺少附件名
- **WHEN** 上游未提供文件名
- **THEN** 报错且不输出响应体

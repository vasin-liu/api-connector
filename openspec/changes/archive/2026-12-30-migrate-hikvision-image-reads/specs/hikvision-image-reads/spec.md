## ADDED Requirements

### Requirement: 受限图片下载
Web SHALL 校验目标、认证和图片类型，直接返回有效图片的原始字节。

#### Scenario: 下载过车图片
- **WHEN** 传入合法文件路径
- **THEN** 仅向固定源站发起一次 GET，不发送签名正文

#### Scenario: 非法文件路径
- **WHEN** 请求包含路径遍历或查询注入
- **THEN** 不向上游发起请求

#### Scenario: 错误响应
- **WHEN** 上游返回错误 JSON
- **THEN** 返回失败，禁止以图片形式返回

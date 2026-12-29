## ADDED Requirements

### Requirement: 首次登录与响应有效期
启用 loginBeforeBusiness 的协议 SHALL 在无可用会话时先执行认证 Flow，并按 ttlSecondsPath 指定的正整数秒数确定有效期。刷新必须检查发起挑战的会话代次。

#### Scenario: 精确到期
- **WHEN** 当前时间达到会话截止时间
- **THEN** 新请求不会继续使用旧令牌，先获取新代次

#### Scenario: 并发旧代挑战
- **WHEN** 同一代次收到多个挑战且已完成一次刷新
- **THEN** 其余调用复用已刷新的新代次

#### Scenario: 无效期限
- **WHEN** 指定了有效期路径但未得到正整数秒数
- **THEN** 不发布可复用会话

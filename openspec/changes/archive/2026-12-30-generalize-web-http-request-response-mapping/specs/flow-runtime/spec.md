## ADDED Requirements

### Requirement: 显式 JSON 对象绑定
运行时 SHALL 在配置 input.object 时仅编码对应执行变量，缺失时拒绝发送，不回退到执行上下文。

#### Scenario: 额外变量隔离
- **WHEN** 步骤绑定一个对象且执行上下文还包含地址和内部调用标识
- **THEN** 仅指定对象进入请求体

#### Scenario: 对象引用不存在
- **WHEN** 显式对象引用无法解析
- **THEN** 不发送 HTTP 请求

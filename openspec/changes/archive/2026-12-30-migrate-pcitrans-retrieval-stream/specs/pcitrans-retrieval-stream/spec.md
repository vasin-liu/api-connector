## ADDED Requirements

### Requirement: 检索流传递
Web SHALL 逐事件交付检索结果，在结束、失败或取消时关闭流。

#### Scenario: 延迟第二个事件
- **WHEN** 上游暂未完成
- **THEN** 第一个完整事件可被读取且请求不重发

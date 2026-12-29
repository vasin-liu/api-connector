# pcitrans-retrieval-stream Specification

## Purpose

承接 PCI 检索流。

仅固定检索路径使用 StreamBody，限制单事件、总时间及源站，禁止重放。保留注释和结束标志语义，异常中止。

## Requirements

### Requirement: 检索流传递
Web SHALL 逐事件交付检索结果，在结束、失败或取消时关闭流。

#### Scenario: 延迟第二个事件
- **WHEN** 上游暂未完成
- **THEN** 第一个完整事件可被读取且请求不重发

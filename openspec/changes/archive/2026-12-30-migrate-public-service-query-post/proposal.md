## Why
公共服务的摘要和签名校验入口使用 GET，旧客户端向固定厂商路径发 POST，业务参数全部放在 URL 中。现有 JSON 对象请求无法表示旧客户端发送的字面量 null。

## What Changes
- 为两个只读入口声明受控的 POST 查询参数来源和固定 JSON null 请求体。
- 将 OpCode、OpDesc、Data 转换为既有结果，保留布尔值 false 和文本摘要。

## Capabilities
### New Capabilities
- `public-service-query-post` 绑定只接受查询参数的公共服务操作。

## Impact
Web 层输入和协议校验、操作注册、两个协议定义、回环测试与迁移台账。

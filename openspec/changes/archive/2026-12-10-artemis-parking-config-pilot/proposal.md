# Proposal

## Why

现有模拟试点在测试代码中拼接 Artemis 剩余车位查询定义。提取独立配置后，调用方可通过正常加载和执行入口查询不同停车场，并验证错误诊断。

## What Changes

- 提供可加载的剩余车位查询定义，运行时从调用参数获取停车场编号，从测试配置获取网关地址和凭据引用。
- 提供本地验收命令，通过现有模拟器核对两组请求、签名和业务结果，并覆盖配置缺失、验签失败和响应超时。

## Capabilities

### New Capabilities

### Modified Capabilities

- `protocol-validation` 增加配置化剩余车位查询的端到端验收。

## Impact

范围限定在 `api-connector` 的配置、协议样例和测试。使用合成凭据和本地模拟服务。`system-thirdpart` 接入和真实网关抽验留待后续。

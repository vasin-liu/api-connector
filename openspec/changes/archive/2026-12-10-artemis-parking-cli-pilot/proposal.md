# Proposal

## Why

停车配置试点已通过 Maven 验收。开发者仍需要一个可直接运行的查询示例，用于本地模拟和后续厂商联调。

## What Changes

- 提供独立 Java 21 示例命令，加载现有停车 YAML，接受网关地址和停车场编号，从环境变量读取显式 AK/SK。
- 将成功结果输出为停车场编号和剩余车位数，失败时打印脱敏错误并返回可区分的退出码。
- 用本地模拟器验证命令行进程、成功结果和失败退出码。

## Capabilities

### New Capabilities

- `artemis-parking-cli` 提供独立的剩余车位查询示例入口。

### Modified Capabilities

## Impact

变更限于 `api-connector` 的示例和模拟验收，复用停车协议定义。真实网关验收留待联调环境恢复。

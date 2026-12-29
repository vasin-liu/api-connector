# Proposal

## Why

system-thirdpart 已承载生产接口。Artemis 示例只能证明部分协议能力，无法说明替换会影响哪些调用方。先建立可复查的迁移基线，让首个 Web 宿主有明确验收对象。

## What Changes

- 盘点旧服务所有 HTTP 操作，关联协议能力、消费者、迁移批次及回滚入口。
- 为首批只读操作建立脱敏样例和离线契约校验，输出可定位的差异。
- 核对 DataSync 主动读取、分页和检查点能力，形成缺口清单。

## Capabilities

### New Capabilities

- `thirdpart-contract-verification` 负责核对存量路由覆盖率及逐操作的兼容性证据。

### Modified Capabilities

无。

## Impact

本仓库新增迁移资料和离线测试。只读分析两个关联仓库，不修改生产路由、引擎 API 或 DataSync。Web 宿主和真实联调另行提案。

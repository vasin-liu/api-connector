## Why
旧海康事件订阅和取消订阅接口会修改上游状态，必须隔离授权和回调目标，避免超时后重复提交。

## What Changes
分别新增两个默认关闭的 Artemis POST 入口，校验事件列表、订阅选项和受信回调地址，按旧 Result 布尔契约返回。

## Capabilities
### New Capabilities
- `hikvision-event-subscriptions` 一次性提交订阅与取消订阅变更。

## Impact
Web 签名绑定、路由目录、部署属性、测试和迁移台账。不更改调度和上游状态管理。

## Why
旧违法库收藏、事件删除涉及不可重放的变更操作。
## What Changes
两条 POST 分别使用默认关闭的实例和独立入口鉴权。
## Capabilities
### New Capabilities
- `dahua-isolated-writes` 大华单次写入。
## Impact
Web、协议、台账和离线回归。
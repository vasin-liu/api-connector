## Why
大华车辆检索和违法计数需要先完成双阶段登录。
## What Changes
接入四条计数和两条检索，先覆盖无 method 的 MD5 挑战。
## Capabilities
### New Capabilities
- `dahua-vehicle-reads` 双阶段登录与车辆读取。
## Impact
Web、引擎协议、离线桩及台账。
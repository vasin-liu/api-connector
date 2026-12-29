## Why
DataSync 需要组织和人员的全量、增量读取，旧接口使用不同的登录和业务认证。
## What Changes
接入四个只读入口，保留 unifyUSser 路径拼写。
## Capabilities
### New Capabilities
- `unified-directory` 统一用户目录读取。
## Impact
Web 认证、协议、台账与离线桩。
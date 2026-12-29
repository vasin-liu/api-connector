## Why
旧部署用 GET /healthz 判断进程是否存活。
## What Changes
提供本地探针并在核对工具中区分本地入口与厂商配置。
## Capabilities
### New Capabilities
- `local-health` 旧健康探针契约。
## Impact
Web 和台账。
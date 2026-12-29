## Why
IDPS 单次查询采用 AK/SK 头签名。

## What Changes
接入 15 条 IDPS GET，复用引擎 HMAC 管线。

## Capabilities
### New Capabilities
- `idps-signed-reads` 接入 15 条 IDPS GET，复用引擎 HMAC 管线。

## Impact
Web、协议资源、离线测试和内部规格。

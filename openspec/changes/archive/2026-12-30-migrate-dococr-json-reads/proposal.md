## Why
旧服务支持文档链接和 Base64 两条识别链路。
## What Changes
接入 JSON 识别，隔离文件来源，保留失败状态。
## Capabilities
### New Capabilities
- dococr-json-reads
## Impact
Web、协议、运维和测试。旧 multipart 控制器直接返回暂不支持，暂不计入。

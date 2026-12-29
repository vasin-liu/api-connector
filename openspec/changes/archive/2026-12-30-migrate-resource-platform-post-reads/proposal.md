## Why
共享配置分页和信号相位查询使用 POST 入口，仍属于只读操作，且复用资源平台源站。

## What Changes
- 接入 getSysPlatformShareList 和 semforoInfoPage。
- 共享配置以 JSON POST 查询，信号灯参数转换为 GET 查询并单独绑定 token 请求头。

## Capabilities
### New Capabilities
- `resource-platform-post-reads` 资源平台共享列表和信号相位读取。

## Impact
Web 资源平台协议、凭据头校验、DTO 转换、回环测试和目录。

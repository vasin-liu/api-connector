## Context
HikvisionController 的 publishTerminalScreenshot 通过 HikvisionClient 向固定 Artemis 截图路径发送 JSON。HikPublishTerminalScreenshotVO 定义 type、value、requestIp。旧客户端从 data 的 i 参数解码 Base64，向调用方返回临时 URL。

## Goals / Non-Goals
只提供该查询，不下载图片、不缓存 URL、不代发订阅或签发登录令牌。

## Decisions
使用独立 hikmore 开关、网关令牌和 AppKey/AppSecret，启用前核对终端授权。仅传递三个字符串字段。固定调用一次，超时由用户确认终端状态。接受合法 UTF-8 的 HTTP(S) 地址，禁止嵌入用户信息。URL 含访问授权，禁止写日志、测试样本和台账。拒绝重复或缺失的 i 参数，业务失败丢弃数据。

## Risks / Trade-offs
可能触发设备截图，禁止双发、自动重试或生产试探。单独关闭 hikmore 并恢复旧路径即可回退。旧服务可能接受非标准 Base64，部署前使用脱敏样本校对。

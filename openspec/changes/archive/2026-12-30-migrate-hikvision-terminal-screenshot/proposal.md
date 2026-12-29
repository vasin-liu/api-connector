## Why
海康诱导屏截屏入口需要按旧 SDK 解码代理地址，普通设备列表投影无法返回临时图片 URL。

## What Changes
增加一个独立、默认关闭的签名查询入口及单次发送测试。禁止跟随厂商返回的 URL。

## Capabilities
### New Capabilities
- `hikvision-terminal-screenshot` 查询终端截图临时地址。

## Impact
Web 签名实例、设备响应映射、协议、契约测试和台账。

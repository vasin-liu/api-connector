## Why
海康事件和过车图片需直接传递二进制，当前 Web 执行器将响应转为字符串。
## What Changes
增加受限图片响应，支持事件图片和两种 PMS 下载方式。
## Capabilities
### New Capabilities
- hikvision-image-reads 海康图片读取
## Impact
Web 执行器、PMS 输入、Artemis 签名配置、测试和目录。

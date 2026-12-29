## Context
DococrController 读取 data，PciDococrClient 发送 attachments 或 file_name 和 file_base64，结果来自 mdContent。
## Goals / Non-Goals
保留文本和失败状态，不实现旧端未支持的上传。
## Decisions
两个独立开关。链接须匹配部署指定 HTTPS 文件源站。限制文件名为单段，沿用 1 MiB JSON 上限，禁止重放。
## Risks / Trade-offs
部署需核对文件大小和源站重定向策略。关闭对应实例回退。

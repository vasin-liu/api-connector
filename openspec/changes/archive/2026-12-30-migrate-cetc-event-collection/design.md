## Context
CetcClient 将 EventCollectRequest 序列化为 UTF-8 JSON，使用十六字节密钥加密后提交 data。
## Goals / Non-Goals
只发送已声明字段，校验七个非空项，不获取图片和视频。
## Decisions
复用已有引擎管线，固定路径，一次写入，任何未知结果禁止重放。错误消息不得包含密钥或加密信封。
## Risks / Trade-offs
真实样本需确认可选空字段的处理。关闭 cetc.enabled 回退。

## Context
事件图片和 V35 为 POST。旧版 PMS 使用 GET，仅签名时包含 appkey 正文。
## Goals / Non-Goals
保持原始图片字节，不提供任意 URL 下载或通用代理。
## Decisions
仅允许受限相对图片路径，拒绝路径遍历和编码注入。响应检查图片标识和大小，不把 JSON 错误当图片。
## Risks / Trade-offs
仅做本地合成图片验证。暂限 JPEG、PNG，PMS 只接受 JPEG。禁用对应图片实例回退旧入口。

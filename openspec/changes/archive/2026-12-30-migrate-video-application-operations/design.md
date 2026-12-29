## Context
VideoApplicationClient 通过 multipart 登录，opCode 为零成功，按请求 DTO 调用固定上游。
## Goals / Non-Goals
保留十二条入口和 DTO。不公开平台登录接口，不连接真实视频设备。
## Decisions
查询、播放会话、云台、预置位、加载方案分实例隔离。播放和进度控制共享会话。仅按部署选定 MD5 或 SHA-256 摘要，不降级为明文。十分钟后重新登录，未引入后台保活。禁止重放。
## Risks / Trade-offs
旧端支持原密码和保活，需部署前核对摘要模式及长播放会话。关闭对应实例，核对设备状态后再回退。

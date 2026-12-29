## Context
IvspClient 使用独立登录路径、四小时会话、x_auth_token 和 opCode。退订发送 JSON null。
## Goals / Non-Goals
保留 ReqBody.data 和分页外壳，排除 receive。
## Decisions
复用视频平台 multipart 表单。查询和两种写入分开启用，订阅回调必须匹配部署值。
## Risks / Trade-offs
只支持显式摘要模式，部署核对旧端 secureEncryption。离线验证，禁用实例并核对订阅状态后回退。

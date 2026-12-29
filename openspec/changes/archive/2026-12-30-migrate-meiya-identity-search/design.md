## Context
旧检索返回完整服务结果，视综仅取首项，大华逐项处理。
## Goals / Non-Goals
保留三种返回契约，禁止调用方修改部署身份或目标。
## Decisions
固定检索地址，图片地址限定部署来源，不在本地下载。各项按顺序请求，失败保留错误。
## Risks / Trade-offs
现场核对证件类型、图源、阈值与返回数据。关闭 identitysearch.enabled 回退。

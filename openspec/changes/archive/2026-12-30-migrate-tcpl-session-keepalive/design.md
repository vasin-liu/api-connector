## Context
DahuaTcplClient 将指定会话作为保活对象，HTTP 正常完成后返回 true。
## Goals / Non-Goals
不发布登录、不共享会话、不接受额外认证头。
## Decisions
票据仅用于请求内，绑定固定目标的主体和 X-Subject-Token，响应正文不外发。
## Risks / Trade-offs
旧端没有解析业务码，待现场核对，关闭 tcplalive.enabled 回退。

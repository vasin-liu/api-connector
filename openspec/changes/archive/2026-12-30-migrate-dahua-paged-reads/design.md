## Context
buildIllegalBody 将控制器页码写入请求体，四条接口还使用 buildPageUri。
## Goals / Non-Goals
兼容默认 1/20 与显式分页。不写入违法库，不删除事件。
## Decisions
按固定路径区分 URL 和 JSON 双写、仅 JSON、事件原始分页。解析机动车图片数组或字符串，禁止跟随链接。
## Risks / Trade-offs
复用 B27 登录限制。只按路径回退，不影响其他车辆查询。
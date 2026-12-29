## Context
DikeClient 将 VO 用 Fastjson 提交至 /wf/wfxr，400 为业务拒绝。控制器成功不返回数据。
## Goals / Non-Goals
按 DTO 的非空约束验证，保留 picture_face 和 Iddm，禁止转发额外字段。
## Decisions
只对明确成功编码 200 或 0 返回成功。未知编码、断连与格式错误均不重放。不回显厂商原文。
## Risks / Trade-offs
旧实现仅排除 400，其他成功编码待确认。沿用 1 MiB 限制。关闭 dike.enabled 回退。

## Context
HpGovSmsClient 对固定 /emp/send 发送表单。
## Goals / Non-Goals
保留布尔业务结果，不承担调度。
## Decisions
凭据由部署注入，表单逐项编码，禁止重试。
## Risks / Trade-offs
超时结果未知，关闭 hpgovsms.enabled 回退。

## Context
UccTokenClient 核验使用 POST 表单，人员查询固定 size=1，组织查询通过 BaseClient 发送 JSON。成功状态 0000。
## Goals / Non-Goals
保留分页 start、size、total 和 rows，核验不返回票据。排除信息查询、续期和下线。
## Decisions
固定目标，保留 TLS 校验，表单逐值编码，失败响应不暴露上游原文。部署须禁记完整入站查询串。
## Risks / Trade-offs
需核对证书信任链和特殊字符。关闭 uccreads.enabled 回退。

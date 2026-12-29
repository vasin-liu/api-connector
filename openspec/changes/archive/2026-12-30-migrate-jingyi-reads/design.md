## Context
JingyiClient 把 unitcode 和服务端 authKey 放入查询串，发送对应 VO。
## Goals / Non-Goals
仅迁移三个固定列表，不提供动态转发。
## Decisions
复用 QUERY 密钥绑定。入参按 VO 过滤，返回按 JsonProperty 投影。失败保留业务错误，禁止回显凭据。
## Risks / Trade-offs
严禁记录查询串和个人数据。仅用合成回环样本。停用实例回退旧端。

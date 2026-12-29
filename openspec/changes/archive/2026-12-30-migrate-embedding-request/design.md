## Context
EmbeddingInvokeService 调用 EmbeddingClient.embedding，返回第一条记录的 embedding。
## Goals / Non-Goals
兼容单文本，不开放任意模型、批量输入或旧 text2embedding。
## Decisions
模型由部署配置，默认 TransEmbedding。固定 POST /openai/v1/embeddings，禁止重放。校验有限数值。
## Risks / Trade-offs
空向量及畸形返回显式失败。上线前核对模型配置与样本，关闭 embedding.enabled 回退。

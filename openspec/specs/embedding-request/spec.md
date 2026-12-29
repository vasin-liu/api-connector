# embedding-request Specification

## Purpose

承接 EmbeddingController 的单文本向量化请求。

模型由部署配置，默认 TransEmbedding。固定 POST /openai/v1/embeddings，禁止重放。校验有限数值。

## Requirements

### Requirement: Single text embedding
Web SHALL use the deployment model and return only the first nonempty finite numeric vector from the first record.

#### Scenario: Valid request
- **WHEN** an authorized caller posts text in data to /embedding/v1/embeddings
- **THEN** send input and the configured model once and return the first embedding

#### Scenario: Invalid response
- **WHEN** the first vector is missing or malformed
- **THEN** fail without replay

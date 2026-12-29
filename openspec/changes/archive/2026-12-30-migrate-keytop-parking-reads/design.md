## Context
KeytopClient 按字段排序后追加服务端密钥，签名写入 JSON。KeytopInvokeService 解包字符串 data。
## Goals / Non-Goals
仅迁移两条 GET，不对外开放任意签名。
## Decisions
派生毫秒时间和数字请求号，复用引擎 sorted-query、HASH sink、MD5 大写摘要和 concat。按旧 DTO 限定字段，校验日期。固定第 1 页，默认 1000 条。失败不重试。
## Risks / Trade-offs
请求号跨节点唯一性和时钟偏差需联调。关闭独立实例后恢复旧路由。
## Context
XinyuezhilianClient 对实际正文、毫秒时间、应用标识和 UUID 随机数签名。
## Goals / Non-Goals
保留四字段查询，不接受用户签名和外部地址。
## Decisions
对编码后的 UTF-8 字节签名后直接发送同一正文。失败不得伪装成无记录。
## Risks / Trade-offs
仅本地回环验证。禁止记录密钥或位置数据，禁用实例回退旧入口。

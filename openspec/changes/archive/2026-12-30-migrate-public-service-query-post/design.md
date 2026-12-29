## Context
PublicServiceClient.checkSign 和 hash 均调用 post(url, null, null)。BaseClient.postHttpRequest 经 JSON.toJSONString 处理空参数并设置 application/json。PublicServiceResult 依据 OpCode 是否为 0 返回 200 或 400，BaseResult.toResult 取 OpDesc 和 Data。

## Goals / Non-Goals
迁移两条只读查询并保持入口 GET。旧对称加解密入口接收外部密钥，当前约束禁止调用方注入密钥，因此单独保留待迁移。

## Decisions
使用独立默认关闭实例。仅允许所有输入为 POST_QUERY 的 GET 映射到固定 POST。校验查询名、固定全局 null 字面量和单次请求限制。复用 concat 字节管线，不放宽传输层缺失请求体保护。新增 $boolean 投影，复用 $string。上游业务失败时丢弃 Data。

## Risks / Trade-offs
所有参数逐个编码，避免旧版 origin 拼接引入额外查询项。现场应比对特殊字符和厂商响应大小写，关闭 URL 查询串日志。仅使用本机桩，停用实例并恢复旧路径可回退。

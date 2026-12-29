## Context
旧下载循环末块写入整个缓冲区，会补入错误字节。
## Goals / Non-Goals
保留附件名与类型，按真实长度返回，排除旧尾部污染。
## Decisions
沿用资源平台会话，仅读取最终成功请求的类型和文件名，拒绝票据回显及错误响应。
## Risks / Trade-offs
内存缓冲，现场核对最大文件。关闭 resplatform.enabled 回退。

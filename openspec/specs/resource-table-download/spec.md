# resource-table-download Specification

## Purpose

承接资源表下载。

沿用资源平台会话，仅读取最终成功请求的类型和文件名，拒绝票据回显及错误响应。

旧下载循环末块写入整个缓冲区，会补入错误字节。

## Requirements

### Requirement: 资源表附件
Web SHALL 对固定资源表端点携带内部授权并返回准确字节。

#### Scenario: 缺少附件名
- **WHEN** 上游未提供文件名
- **THEN** 报错且不输出响应体

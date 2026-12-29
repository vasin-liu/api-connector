# public-sso-lookups Specification

## Purpose

承接公服票据校验和用户 ID 查询。

票据在传输前单次取出，固定路径，响应字段白名单。

PublicServiceClient 分别提交 JSON 和查询参数。

## Requirements

### Requirement: 公服票据查询
Web SHALL 按请求单次使用票据，分别返回校验结果和用户标识。

#### Scenario: 票据回显
- **WHEN** 厂商回显完整票据
- **THEN** 拒绝响应且不重试

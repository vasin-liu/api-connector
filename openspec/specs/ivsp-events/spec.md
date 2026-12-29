# ivsp-events Specification

## Purpose

事件计数、分页、订阅和退订依赖平台认证与嵌套请求体。

复用视频平台 multipart 表单。查询和两种写入分开启用，订阅回调必须匹配部署值。

## Requirements

### Requirement: 事件操作隔离
Web SHALL 隔离平台凭据，仅向固定路径发送事件参数。

#### Scenario: 分页
- **WHEN** 上游成功返回事件列表
- **THEN** 将 pageNum、pageSize 和 data 转换为 current、size 和 records

#### Scenario: 回调不符
- **WHEN** 请求包含未配置的回调
- **THEN** 在登录前拒绝，不发送订阅

#### Scenario: 取消订阅
- **WHEN** 独立退订实例获授权
- **THEN** 仅执行一次，正文为 JSON null

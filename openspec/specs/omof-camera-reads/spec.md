# omof-camera-reads Specification

## Purpose

OMOF 摄像机和共享设备分页需要平台会话和字段隔离。

摄像机、原始记录、共享设备分别授权。原始记录只允许部署列出的标量字段。共享别名必须在部署白名单中且为单段路径，不能指定登录地址。类型化设备投影剔除 sbyhm 和 sbkl。拒绝异常分页，不将登录或业务错误伪装为空页。

## Requirements

### Requirement: OMOF 设备分页
Web SHALL 隔离登录凭据，按部署约束选择目标和返回字段。

#### Scenario: 设备读取
- **WHEN** 合法请求指定页码和页大小
- **THEN** 按偏移量及上限查询，返回基于请求的分页且不含设备口令

#### Scenario: 非法别名
- **WHEN** 设备类型不在允许列表
- **THEN** 登录前拒绝请求

#### Scenario: 业务失败
- **WHEN** 平台状态码非零
- **THEN** 明确失败且不返回记录

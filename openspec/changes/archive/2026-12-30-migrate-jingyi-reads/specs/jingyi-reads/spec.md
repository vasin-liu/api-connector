## ADDED Requirements

### Requirement: 警翼列表查询
Web SHALL 使用服务端 authKey 和独立 unitcode 调用固定列表。

#### Scenario: 缺少单位
- **WHEN** 无 unitcode
- **THEN** 不调用上游

#### Scenario: 视频筛选
- **WHEN** 提供时间筛选和人员姓名
- **THEN** 按旧端下划线字段出站，保留响应 DTO 别名

# traffic-query-batch Specification

## Purpose

用首批 22 条百度交通只读操作检验配置复用及验收方式，保留旧调用路径、参数语义、分页字段和实例凭据隔离。

## Requirements

### Requirement: 分批装载
宿主 SHALL 按厂商资源装载操作，合并后校验重复路由和实例引用，保留原有五条操作。百度交通默认关闭。

#### Scenario: 开启批次
- **WHEN** 启用独立的百度交通实例
- **THEN** 22 条 GET 使用该实例的目标地址、调用令牌和 AK，仅转发声明字段

### Requirement: 逐接口兼容
宿主 SHALL 保留显式必填参数、可选字段省略、默认页码和返回投影，禁止自动重放。

#### Scenario: 路网分页
- **WHEN** roadrank 未提供分页参数且返回 dataList
- **THEN** 出站使用 pageindex=1 和 pagecount=10，返回 list

#### Scenario: 逐条验收
- **WHEN** 执行离线契约测试
- **THEN** 每条操作检查实际请求、成功数据及厂商错误，未授权和缺失必填参数不出站

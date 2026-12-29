# pyzhbc-parking-reads Specification

## Purpose

番禺智慧泊车的停车场、泊位、公共服务和工单查询需要登录和逐请求签名。

在传输前绑定时间戳和签名，运行时管理令牌。缓存一分钟，仅接受扣除旧端 100 秒安全余量后仍至少可用一分钟的会话。短会话明确失败。

## Requirements

### Requirement: 泊车签名会话
Web SHALL 隔离调用方参数和部署凭据，使用固定目标和服务端生成的签名。

#### Scenario: 获取数据
- **WHEN** 查询由入口鉴权通过
- **THEN** 仅将允许的分页和时间参数纳入请求，按 state 10000 判断成功

#### Scenario: 登录失败
- **WHEN** 令牌缺失或有效时间不足
- **THEN** 不调用业务接口

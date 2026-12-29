## Why
旧海康 PMS 将应用标识放在 JSON 正文首字段，并对实际发送字节、路径和应用密钥计算令牌。停车场、车辆出入分页、增量过车三条旧查询需按此契约接入。

## What Changes
接入三条独立配置下的 JSON 查询，复用引擎内置正文拼接和摘要管线，保留原响应 DTO 大小写与嵌套业务码。

## Capabilities
### New Capabilities
- `hikvision-pms-reads` 停车场及进出记录查询。

## Impact
Web 绑定、协议声明、配置、离线契约测试与台账。不修改引擎。

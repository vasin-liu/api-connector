## ADDED Requirements

### Requirement: IVS 多源会话
Web SHALL 仅为配置源创建会话，按源隔离并在注销后丢弃。

#### Scenario: 未配置源
- **WHEN** code3rd 不在部署清单中
- **THEN** 本地拒绝且不发送登录请求

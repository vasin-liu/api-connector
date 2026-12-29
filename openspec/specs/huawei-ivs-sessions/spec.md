# huawei-ivs-sessions Specification

## Purpose

承接华为 IVS 多源查询和注销。

各源独立实例、固定地址、串行保护会话。注销后清理，失败不自动重发。禁止返回会话和带用户凭据的播放地址。

## Requirements

### Requirement: IVS 多源会话
Web SHALL 仅为配置源创建会话，按源隔离并在注销后丢弃。

#### Scenario: 未配置源
- **WHEN** code3rd 不在部署清单中
- **THEN** 本地拒绝且不发送登录请求

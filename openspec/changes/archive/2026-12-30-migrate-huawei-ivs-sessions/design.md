## Context
旧客户端按 code3rd 管理 25 分钟 JSESSIONID。
## Goals / Non-Goals
保持独立登录并共享同源会话，不关闭 TLS 校验。
## Decisions
各源独立实例、固定地址、串行保护会话。注销后清理，失败不自动重发。禁止返回会话和带用户凭据的播放地址。
## Risks / Trade-offs
现场配置证书信任和每源权限。关闭 huawei-ivs.enabled 回退。

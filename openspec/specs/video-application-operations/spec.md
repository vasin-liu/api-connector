# video-application-operations Specification

## Purpose

视频平台查询、调阅和控制使用平台表单登录和独立令牌头。

查询、播放会话、云台、预置位、加载方案分实例隔离。播放和进度控制共享会话。仅按部署选定 MD5 或 SHA-256 摘要，不降级为明文。十分钟后重新登录，未引入后台保活。禁止重放。

## Requirements

### Requirement: 视频操作的会话隔离
Web SHALL 使用固定 multipart 登录和服务端凭据，按 DTO 投影业务请求，禁止业务重放。

#### Scenario: 未授权或缺少控制参数
- **WHEN** 入口凭据无效或缺少必填项
- **THEN** 不访问上游

#### Scenario: 控制结果不明
- **WHEN** 上游拒绝或未返回可确认结果
- **THEN** 单次执行后报错，不重新发送

#### Scenario: 查询成功
- **WHEN** 平台返回 opCode 零
- **THEN** 仅返回目标 DTO，令牌不得回显

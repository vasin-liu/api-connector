# Design

## Context
九识配置 tokenUrl 与 gpsQueryUrl，登录返回动态秒数。现有运行时支持挑战触发认证和 Cookie。

## Goals / Non-Goals
在同一进程内复用认证，覆盖真实 HTTP 边界。无生产切流或跨进程共享。

## Decisions
默认关闭，服务端配置同源路径和独立凭据。登录先于查询，认证协调按实例隔离。仅明确信号可重放。业务失败不透传厂商诊断。

## Risks / Trade-offs
现场路径、Cookie 属性、失效码需核对。切回旧路由再停用实例。

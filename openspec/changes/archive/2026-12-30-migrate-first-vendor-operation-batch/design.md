# Design

## Context
旧库 4c16abd 的 BaiduJiaotongController 有 22 条 GET，6 条显式参数，其余使用 DTO。BaiduClient 统一注入 AK。

## Goals / Non-Goals
验证批量配置和可复查的契约。无新认证算法、生产请求或跨系统部署。

## Decisions
按实例拆分资源。共享 map-key，单独实例前缀和开关。按实际 DTO 字段白名单绑定，避免转发调用者 AK。保留 v2、v4、tesopenapi 三类路径。独立测试清单核对路由和上下游参数。

## Risks / Trade-offs
静态 DTO 不能证明线上序列化细节。先通过本地桩，按路由灰度，未核实前旧服务继续承载。

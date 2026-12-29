# Design

## Context
旧版 BaiduMapInvokeService.driving 仅传起终点，DirectionDrivingDTO 返回对象，建议查询返回数组。

## Goals / Non-Goals
覆盖固定 GET、查询参数和 JSON 结果。暂不支持动态上传协议或自动迁移其他厂商。

## Decisions
类路径绑定表映射路径到实例、协议 ID 和必填变量。实例从环境加载独立凭据并复用客户端。使用递归投影保留 DTO 字段与 steps。宿主不接收调用方指定的地址或协议。

## Risks / Trade-offs
静态投影需跟随 DTO 更新。仅以本地桩验证，生产回退保留旧路由。

# Design

## Context
旧服务 4c16abd 使用 Artemis SDK 查询剩余车位。已有 parking YAML 使用同一 bodyJson 生成摘要和发送内容。

## Goals / Non-Goals
复用现有协议，独立实例凭据，验证 HTTP 边界。暂不部署或扩展为任意签名脚本。

## Decisions
宿主按实例加载密钥对，正文只序列化一次。使用受控的签名头集合，保留内部取消标识。旧 SDK 的 code 0 映射业务成功。默认关闭。

## Risks / Trade-offs
Phase0 自带测试默认值，发布前必须检查绑定与实际凭据。离线验签无法证明现场网关兼容。回切原服务后停用实例。

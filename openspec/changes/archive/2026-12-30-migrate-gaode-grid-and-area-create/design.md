## Context
GaodeTrafficClient.peopleflowGridWktCalc 和 customAreaCreate 都从 getPublicKey 设置请求体 userKey，签名只含 clientKey 与 timestamp。返回分别为 flow 对象和字符串。

## Goals / Non-Goals
保留入口 POST，隔离读取与写入。禁止生产调用、自动重试和双发。

## Decisions
仅 signedQuery 允许 bodyKey 显式复用 accessKey 属性，两个 ref 不同。部署时访问凭据只解析一次，查询串用百分号编码，JSON 字符串经 Jackson 转义后保存为独立秘密。受校验的 concat 管线仅将 bodyKey 写入本 API 的 BODY sink。调用方仅能控制投影后的普通字段。

## Risks / Trade-offs
创建结果未知时先到厂商侧核实，不重放。切回旧路由后关闭实例。写入启用前需独立现场验收。

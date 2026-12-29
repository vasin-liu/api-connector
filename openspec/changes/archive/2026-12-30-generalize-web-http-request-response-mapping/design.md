# Design

## Context
现有两个 GET 使用固定的 status、message 和 result。运行时提供 query、header 绑定和 JSON 编码能力。

## Goals / Non-Goals
覆盖单次 GET 和 JSON POST、第二厂商离线验证。暂不引入可执行脚本、配置上传或通用代理。

## Decisions
操作声明来源与变量，协议固定目标及出站位置。JSON Pointer 选择字段，成功条件按 JSON 类型精确比较。显式注册厂商协议并限制可转发头。启动时交叉核对类路径资源。

## Risks / Trade-offs
运行时类型转换和自动重试可能影响请求，使用本地双端测试核验内容与次数。保留原 GET 配置语义，关闭新增实例即可回退。

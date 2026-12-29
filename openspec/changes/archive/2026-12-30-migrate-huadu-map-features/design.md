## Context
HuaduHdmapController 调用 HuaduHdmapInvokeService，HuaduHdmapClient 用 bigType 与 smallType 组成数据集路径，从部署扩展参数读取 token。列表通过 childUriList 链接到单项，详情输入参数为 url。旧 FeaturesDTO 与 FeatureInfoDTO 接收未包裹的 JSON 对象。

## Goals / Non-Goals
独立关闭的实例和入口令牌。只支持旧 HDJTLH 数据服务，不代理地图之外的资源，不主动回访列表链接。

## Decisions
仅接受已配置源站的绝对地址或以单斜杠起始的资源路径。匹配数据集和数字要素 ID，允许末尾 .json。拒绝用户信息、端口漂移、查询、片段和编码路径分隔符。逐段重建 URL，令牌由引擎 QUERY 密钥槽赋值。列表索引从零开始且有序。验证列表和几何字段后按 DTO 投影，异常对象按 502 处理。

## Risks / Trade-offs
现场须核对绝对地址与网关域名、原始 ID 字段的序列化及子资源后缀。禁止记录完整查询串和响应。停用 HDMAP 并恢复旧路由即可回退。

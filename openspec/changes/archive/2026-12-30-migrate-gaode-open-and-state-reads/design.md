## Context
GaodeOpenPlatformClient 使用独立 key。GaodeTrafficClient 对事件和两条路况排序签名。GaodeTrafficService 按枚举覆盖 eventTypeView。

## Goals / Non-Goals
覆盖上述五条读查询。此批次不包含用户区域写入和网格计算。

## Decisions
开放平台采用独立默认关闭实例。仅允许正半径，省略缺失和空值。路况 pubname 限定为部署端公钥别名，防止凭据注入。解压上限 32 MiB，校验数据结构，错误 JSON 和损坏压缩流均视为上游失败。未知事件编号不采纳上游伪造的类型名。

## Risks / Trade-offs
现场核对时间序列化、路况文件体积及自定义 pubname 使用情况。独立关闭开放平台，交通服务可按路径切回旧入口。

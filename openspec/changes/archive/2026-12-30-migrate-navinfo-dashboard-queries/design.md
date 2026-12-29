## Context
Navinfo 读查询采用无会话 GET 和布尔成功标记。

## Goals / Non-Goals
迁移五条看板读取接口，保持默认参数、大小写和分页解包。 不连接生产。

## Decisions
单独前缀和源站。写操作和另一源站留待独立变更。

## Risks / Trade-offs
本地回归不能证明现场配置，切回旧路由后可回退整包。

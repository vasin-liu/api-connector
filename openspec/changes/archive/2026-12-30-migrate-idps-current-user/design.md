## Context
两控制器调用 IdpsClient.currentUser。
## Goals / Non-Goals
仅查询，不签发。
## Decisions
票据发送前单次绑定，拒绝回显和嵌套凭据。
## Risks / Trade-offs
禁记查询串，关闭 idpsuser.enabled 回退。

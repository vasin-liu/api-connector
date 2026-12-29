## Context
ChangchunRoadNetClient 只发送 crossIds，缺省空字符串。
## Goals / Non-Goals
按旧 DTO 投影，不对外暴露上游地址和请求头控制权。
## Decisions
每次生成毫秒时间和无连字符 UUID。空列表返回失败，若旧码为 200 则显式改为 500 防止误判。
## Risks / Trade-offs
启用前核对空集行为。仅本地验证，关闭实例回退旧入口。
